package com.ecommerce.service;

import com.ecommerce.mcp.MockMcpStdioServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpStdioClientIntegrationTest {

    @Test
    void shouldListAndCallToolsOverStandardStdioTransport() {
        String javaCommand = Path.of(System.getProperty("java.home"), "bin", isWindows() ? "java.exe" : "java").toString();
        String classpath = System.getProperty("java.class.path");
        String args = "-cp \"%s\" %s".formatted(classpath, MockMcpStdioServer.class.getName());

        McpStdioClient client = new McpStdioClient(true, javaCommand, args, 5000, new ObjectMapper());

        assertThat(client.available()).isTrue();
        assertThat(client.listTools())
                .extracting("name")
                .contains("mock_echo");

        Map<String, Object> result = client.callTool("mock_echo", Map.of("message", "hello"));

        assertThat(result)
                .containsEntry("tool", "mock_echo")
                .containsEntry("status", "ok")
                .containsEntry("transport", "mcp-stdio");
        assertThat(result.get("result")).isInstanceOf(Map.class);
    }

    private boolean isWindows() {
        return System.getProperty("os.name").toLowerCase().contains("win");
    }
}
