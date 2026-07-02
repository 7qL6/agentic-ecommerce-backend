package com.ecommerce.mcp;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

public class MockMcpStdioServer {

    public static void main(String[] args) throws Exception {
        BufferedInputStream input = new BufferedInputStream(System.in);
        BufferedOutputStream output = new BufferedOutputStream(System.out);
        while (true) {
            String request = readMessage(input);
            if (request.isBlank()) {
                return;
            }
            if (request.contains("\"method\":\"initialize\"")) {
                write(output, """
                        {"jsonrpc":"2.0","id":%s,"result":{"protocolVersion":"2024-11-05","capabilities":{"tools":{}},"serverInfo":{"name":"mock-mcp","version":"1.0.0"}}}
                        """.formatted(idValue(request)));
            } else if (request.contains("\"method\":\"tools/list\"")) {
                write(output, """
                        {"jsonrpc":"2.0","id":%s,"result":{"tools":[{"name":"mock_echo","description":"Echo arguments.","inputSchema":{"type":"object","properties":{"message":{"type":"string"}}}}]}}
                        """.formatted(idValue(request)));
            } else if (request.contains("\"method\":\"tools/call\"")) {
                write(output, """
                        {"jsonrpc":"2.0","id":%s,"result":{"content":[{"type":"text","text":"echo-ok"}],"isError":false}}
                        """.formatted(idValue(request)));
            }
        }
    }

    private static String readMessage(BufferedInputStream input) throws Exception {
        String headers = readHeaders(input);
        if (headers.isBlank()) {
            return "";
        }
        int length = -1;
        for (String line : headers.split("\\r?\\n")) {
            if (line.toLowerCase().startsWith("content-length:")) {
                length = Integer.parseInt(line.substring(line.indexOf(':') + 1).trim());
            }
        }
        if (length <= 0) {
            return "";
        }
        byte[] body = input.readNBytes(length);
        return new String(body, StandardCharsets.UTF_8);
    }

    private static String readHeaders(BufferedInputStream input) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int current;
        while ((current = input.read()) >= 0) {
            buffer.write(current);
            String value = buffer.toString(StandardCharsets.UTF_8);
            if (value.endsWith("\r\n\r\n") || value.endsWith("\n\n")) {
                return value;
            }
        }
        return "";
    }

    private static void write(BufferedOutputStream output, String json) throws Exception {
        byte[] body = json.strip().getBytes(StandardCharsets.UTF_8);
        output.write(("Content-Length: " + body.length + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        output.write(body);
        output.flush();
    }

    private static String idValue(String request) {
        int idIndex = request.indexOf("\"id\"");
        if (idIndex < 0) {
            return "null";
        }
        int colon = request.indexOf(':', idIndex);
        int end = request.indexOf(',', colon);
        int brace = request.indexOf('}', colon);
        if (end < 0 || (brace >= 0 && brace < end)) {
            end = brace;
        }
        return request.substring(colon + 1, end).trim();
    }
}
