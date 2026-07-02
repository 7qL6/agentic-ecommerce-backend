package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CrossEncoderRerankServiceTest {

    @Test
    void shouldUseRemoteBatchScoresWhenEndpointConfigured() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/rerank", exchange -> {
            byte[] response = """
                    {"results":[
                      {"id":"chunk-b","score":9.0},
                      {"id":"chunk-a","score":1.0}
                    ]}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            CrossEncoderRerankService service = new CrossEncoderRerankService(
                    true,
                    "http://localhost:%d/rerank".formatted(server.getAddress().getPort()),
                    "remote",
                    1000,
                    1.0);

            List<KnowledgeChunkView> ranked = service.rerank("battery", List.of(
                    chunk("chunk-a", 0.0),
                    chunk("chunk-b", 0.1)
            ), 2, List.of("battery"));

            assertThat(ranked).extracting(KnowledgeChunkView::getChunkId)
                    .containsExactly("chunk-b", "chunk-a");
        } finally {
            server.stop(0);
        }
    }

    private KnowledgeChunkView chunk(String chunkId, double score) {
        return KnowledgeChunkView.builder()
                .chunkId(chunkId)
                .productId("P011")
                .sourceType("spec")
                .title(chunkId)
                .content("Battery and display details")
                .tags(List.of("battery"))
                .score(score)
                .build();
    }
}
