package com.ecommerce.service;

import com.ecommerce.model.AgentToolDescriptor;
import com.ecommerce.model.McpServerHealthView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Service
public class McpStdioClient {

    private final boolean enabled;
    private final String command;
    private final String args;
    private final String servers;
    private final Duration timeout;
    private final Duration schemaCacheTtl;
    private final ObjectMapper objectMapper;
    private final Map<String, ToolCacheEntry> toolCache = new ConcurrentHashMap<>();

    public McpStdioClient(
            @Value("${app.mcp.stdio.enabled:false}") boolean enabled,
            @Value("${app.mcp.stdio.command:}") String command,
            @Value("${app.mcp.stdio.args:}") String args,
            @Value("${app.mcp.stdio.servers:}") String servers,
            @Value("${app.mcp.stdio.request-timeout-ms:5000}") long timeoutMs,
            @Value("${app.mcp.stdio.schema-cache-ttl-ms:30000}") long schemaCacheTtlMs,
            ObjectMapper objectMapper) {
        this.enabled = enabled;
        this.command = command == null ? "" : command.trim();
        this.args = args == null ? "" : args.trim();
        this.servers = servers == null ? "" : servers.trim();
        this.timeout = Duration.ofMillis(Math.max(1000, timeoutMs));
        this.schemaCacheTtl = Duration.ofMillis(Math.max(1000, schemaCacheTtlMs));
        this.objectMapper = objectMapper;
    }

    public McpStdioClient(boolean enabled, String command, String args, long timeoutMs, ObjectMapper objectMapper) {
        this(enabled, command, args, "", timeoutMs, 30000, objectMapper);
    }

    public boolean available() {
        return enabled && (!command.isBlank() || !serverConfigs().isEmpty());
    }

    public List<AgentToolDescriptor> listTools() {
        if (!available()) {
            return List.of();
        }
        List<AgentToolDescriptor> descriptors = new ArrayList<>();
        for (ServerConfig serverConfig : serverConfigs()) {
            descriptors.addAll(listTools(serverConfig));
        }
        return descriptors;
    }

    public List<McpServerHealthView> health() {
        if (!enabled) {
            return List.of(McpServerHealthView.builder()
                    .serverName("mcp")
                    .transport("mcp-stdio")
                    .available(false)
                    .toolCount(0)
                    .latencyMs(0.0)
                    .errorMessage("MCP stdio is disabled")
                    .checkedAt(Instant.now())
                    .build());
        }
        return serverConfigs().stream().map(this::health).toList();
    }

    public Map<String, Object> callTool(String toolName, Map<String, Object> arguments) {
        if (!available()) {
            throw new IllegalStateException("MCP stdio client is not configured");
        }
        ServerConfig selected = resolveServer(toolName);
        return withSession(selected, session -> {
            Map<String, Object> result = session.request("tools/call", Map.of(
                    "name", toolName,
                    "arguments", arguments == null ? Map.of() : arguments
            ));
            return Map.of(
                    "tool", toolName,
                    "status", "ok",
                    "transport", "mcp-stdio",
                    "server", selected.name(),
                    "result", result
            );
        });
    }

    private <T> T withSession(ServerConfig serverConfig, SessionCallback<T> callback) {
        Process process = null;
        try {
            process = new ProcessBuilder(commandParts(serverConfig)).redirectErrorStream(true).start();
            try (McpSession session = new McpSession(process, objectMapper, timeout)) {
                session.initialize();
                return callback.apply(session);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to communicate with MCP stdio server", exception);
        } finally {
            if (process != null) {
                process.destroy();
                try {
                    if (!process.waitFor(500, TimeUnit.MILLISECONDS)) {
                        process.destroyForcibly();
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    process.destroyForcibly();
                }
            }
        }
    }

    private ServerConfig resolveServer(String toolName) {
        List<ServerConfig> configs = serverConfigs();
        if (configs.size() <= 1) {
            return configs.get(0);
        }
        for (ServerConfig config : configs) {
            try {
                List<AgentToolDescriptor> tools = listTools(config);
                if (tools.stream().anyMatch(tool -> toolName.equals(tool.getName()))) {
                    return config;
                }
            } catch (RuntimeException ignored) {
                // Try the next configured MCP server.
            }
        }
        return configs.get(0);
    }

    private List<AgentToolDescriptor> listTools(ServerConfig serverConfig) {
        ToolCacheEntry cached = toolCache.get(serverConfig.name());
        if (cached != null && cached.fresh(schemaCacheTtl)) {
            return cached.tools();
        }
        try {
            List<AgentToolDescriptor> tools = fetchTools(serverConfig);
            toolCache.put(serverConfig.name(), new ToolCacheEntry(tools, Instant.now(), null));
            return tools;
        } catch (RuntimeException exception) {
            if (cached != null) {
                return cached.tools();
            }
            toolCache.put(serverConfig.name(), new ToolCacheEntry(List.of(), Instant.now(), exception.getMessage()));
            return List.of();
        }
    }

    private List<AgentToolDescriptor> fetchTools(ServerConfig serverConfig) {
        return withSession(serverConfig, session -> {
            Map<String, Object> result = session.request("tools/list", Map.of());
            Object tools = result.get("tools");
            if (!(tools instanceof List<?> toolList)) {
                return List.of();
            }
            List<AgentToolDescriptor> descriptors = new ArrayList<>();
            for (Object tool : toolList) {
                if (tool instanceof Map<?, ?> map) {
                    String name = value(map, "name", "");
                    if (!name.isBlank()) {
                        descriptors.add(AgentToolDescriptor.builder()
                                .name(name)
                                .description(value(map, "description", "External MCP stdio tool."))
                                .provider("mcp")
                                .transport("mcp-stdio:" + serverConfig.name())
                                .enabled(true)
                                .inputHints(inputHints(map.get("inputSchema")))
                                .build());
                    }
                }
            }
            return descriptors;
        });
    }

    private McpServerHealthView health(ServerConfig serverConfig) {
        long start = System.nanoTime();
        try {
            List<AgentToolDescriptor> tools = fetchTools(serverConfig);
            toolCache.put(serverConfig.name(), new ToolCacheEntry(tools, Instant.now(), null));
            return McpServerHealthView.builder()
                    .serverName(serverConfig.name())
                    .transport("mcp-stdio")
                    .available(true)
                    .toolCount(tools.size())
                    .latencyMs(elapsedMs(start))
                    .checkedAt(Instant.now())
                    .build();
        } catch (RuntimeException exception) {
            ToolCacheEntry cached = toolCache.get(serverConfig.name());
            return McpServerHealthView.builder()
                    .serverName(serverConfig.name())
                    .transport("mcp-stdio")
                    .available(false)
                    .toolCount(cached == null ? 0 : cached.tools().size())
                    .latencyMs(elapsedMs(start))
                    .errorMessage(exception.getMessage())
                    .checkedAt(Instant.now())
                    .build();
        }
    }

    private List<String> commandParts(ServerConfig serverConfig) {
        List<String> parts = new ArrayList<>();
        parts.add(serverConfig.command());
        parts.addAll(splitArgs(serverConfig.args()));
        return parts;
    }

    private List<ServerConfig> serverConfigs() {
        List<ServerConfig> configs = new ArrayList<>();
        if (!servers.isBlank()) {
            for (String entry : servers.split(";")) {
                String trimmed = entry.trim();
                if (trimmed.isBlank()) {
                    continue;
                }
                String[] parts = trimmed.split("\\|", 3);
                if (parts.length >= 2 && !parts[1].trim().isBlank()) {
                    configs.add(new ServerConfig(
                            parts[0].trim().isBlank() ? "mcp-" + (configs.size() + 1) : parts[0].trim(),
                            parts[1].trim(),
                            parts.length == 3 ? parts[2].trim() : ""
                    ));
                }
            }
        }
        if (configs.isEmpty() && !command.isBlank()) {
            configs.add(new ServerConfig("default", command, args));
        }
        return configs;
    }

    private List<String> splitArgs(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '"') {
                quoted = !quoted;
            } else if (Character.isWhitespace(ch) && !quoted) {
                if (!current.isEmpty()) {
                    parts.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(ch);
            }
        }
        if (!current.isEmpty()) {
            parts.add(current.toString());
        }
        return parts;
    }

    private static String value(Map<?, ?> map, String key, String fallback) {
        Object value = map.get(key);
        return value == null ? fallback : value.toString();
    }

    @SuppressWarnings("unchecked")
    private List<String> inputHints(Object inputSchema) {
        if (!(inputSchema instanceof Map<?, ?> schema)) {
            return List.of();
        }
        Object properties = schema.get("properties");
        if (properties instanceof Map<?, ?> map) {
            return map.keySet().stream().map(Object::toString).toList();
        }
        Object required = schema.get("required");
        if (required instanceof List<?> list) {
            return list.stream().map(Object::toString).toList();
        }
        return List.of();
    }

    @FunctionalInterface
    private interface SessionCallback<T> {
        T apply(McpSession session) throws IOException;
    }

    private record ServerConfig(String name, String command, String args) {
    }

    private record ToolCacheEntry(List<AgentToolDescriptor> tools, Instant cachedAt, String errorMessage) {
        private boolean fresh(Duration ttl) {
            return cachedAt != null && cachedAt.plus(ttl).isAfter(Instant.now());
        }
    }

    private double elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000.0;
    }

    private static final class McpSession implements AutoCloseable {
        private final Process process;
        private final ObjectMapper objectMapper;
        private final Duration timeout;
        private final BufferedInputStream input;
        private final BufferedOutputStream output;

        private McpSession(Process process, ObjectMapper objectMapper, Duration timeout) {
            this.process = process;
            this.objectMapper = objectMapper;
            this.timeout = timeout;
            this.input = new BufferedInputStream(process.getInputStream());
            this.output = new BufferedOutputStream(process.getOutputStream());
        }

        private void initialize() throws IOException {
            request("initialize", Map.of(
                    "protocolVersion", "2024-11-05",
                    "capabilities", Map.of(),
                    "clientInfo", Map.of("name", "multi-agent-ecommerce", "version", "1.0.0")
            ));
            notifyInitialized();
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> request(String method, Map<String, Object> params) throws IOException {
            String id = UUID.randomUUID().toString();
            writeMessage(Map.of(
                    "jsonrpc", "2.0",
                    "id", id,
                    "method", method,
                    "params", params == null ? Map.of() : params
            ));
            long deadline = System.nanoTime() + timeout.toNanos();
            while (System.nanoTime() < deadline) {
                Optional<Map<String, Object>> response = readMessage(deadline);
                if (response.isEmpty()) {
                    break;
                }
                Map<String, Object> message = response.get();
                if (!id.equals(String.valueOf(message.get("id")))) {
                    continue;
                }
                if (message.containsKey("error")) {
                    throw new IllegalStateException("MCP stdio error: " + message.get("error"));
                }
                Object result = message.get("result");
                if (result instanceof Map<?, ?> map) {
                    return (Map<String, Object>) map;
                }
                return Map.of("value", result);
            }
            throw new IllegalStateException("MCP stdio request timed out for method=" + method);
        }

        private void notifyInitialized() throws IOException {
            writeMessage(Map.of(
                    "jsonrpc", "2.0",
                    "method", "notifications/initialized",
                    "params", Map.of()
            ));
        }

        private void writeMessage(Map<String, Object> message) throws IOException {
            byte[] body = objectMapper.writeValueAsBytes(message);
            byte[] header = ("Content-Length: " + body.length + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
            output.write(header);
            output.write(body);
            output.flush();
        }

        private Optional<Map<String, Object>> readMessage(long deadline) throws IOException {
            String headers = readHeaders(deadline);
            if (headers.isBlank()) {
                return Optional.empty();
            }
            int length = contentLength(headers);
            if (length <= 0) {
                return Optional.empty();
            }
            byte[] body = input.readNBytes(length);
            if (body.length != length) {
                return Optional.empty();
            }
            try {
                return Optional.of(objectMapper.readValue(body, new TypeReference<>() {
                }));
            } catch (JsonProcessingException exception) {
                throw new IOException("Failed to parse MCP stdio response", exception);
            }
        }

        private String readHeaders(long deadline) throws IOException {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            int previous = -1;
            int current;
            while (System.nanoTime() < deadline) {
                if (input.available() == 0) {
                    sleepBriefly();
                    continue;
                }
                current = input.read();
                if (current < 0) {
                    break;
                }
                buffer.write(current);
                String value = buffer.toString(StandardCharsets.UTF_8);
                if (value.endsWith("\r\n\r\n") || value.endsWith("\n\n")) {
                    return value;
                }
                previous = current;
            }
            return "";
        }

        private int contentLength(String headers) {
            for (String line : headers.split("\\r?\\n")) {
                String normalized = line.toLowerCase(Locale.ROOT);
                if (normalized.startsWith("content-length:")) {
                    return Integer.parseInt(line.substring(line.indexOf(':') + 1).trim());
                }
            }
            return -1;
        }

        private void sleepBriefly() throws IOException {
            try {
                Thread.sleep(10);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while reading MCP stdio response", exception);
            }
        }

        @Override
        public void close() throws IOException {
            output.close();
            input.close();
        }
    }
}
