package com.ecommerce.service;

import com.ecommerce.model.KnowledgeChunkView;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class RagKnowledgeCorpus {

    private static final List<KnowledgeChunkView> BASE_CHUNKS = List.of(
            chunk("spec-p011", "product_spec", "iPad Mini A17 specs", "P011",
                    "iPad Mini A17 is a compact tablet with portable form factor, support for study and notes scenarios, and smooth note-taking for commuting users.",
                    List.of("tablet", "notes", "study", "portable")),
            chunk("spec-p005", "product_spec", "iPad Air M3 specs", "P005",
                    "iPad Air M3 provides stronger performance for multitasking, office work, and long-form handwritten notes, but it sits above the 4000 RMB budget line.",
                    List.of("tablet", "office", "notes", "performance")),
            chunk("spec-p012", "product_spec", "Huawei MatePad Air specs", "P012",
                    "Huawei MatePad Air is a balanced tablet for office, meetings, and productivity, with note-taking friendly positioning and strong value.",
                    List.of("tablet", "office", "notes", "value")),
            chunk("spec-p006", "product_spec", "Xiaomi Pad 7 Pro specs", "P006",
                    "Xiaomi Pad 7 Pro is a value-focused Android tablet suited for casual note-taking, classes, and media use.",
                    List.of("tablet", "value", "study", "notes")),
            chunk("review-p011", "review_summary", "iPad Mini A17 review summary", "P011",
                    "Review summary: users praise the iPad Mini A17 for portability and quick note capture, while the smaller screen is better for mobile notes than split-screen productivity.",
                    List.of("review", "notes", "portable")),
            chunk("review-p005", "review_summary", "iPad Air M3 review summary", "P005",
                    "Review summary: users value the iPad Air M3 for fluid handwriting, accessory ecosystem, and performance, though the price is often considered high for budget-sensitive buyers.",
                    List.of("review", "notes", "performance", "budget")),
            chunk("guide-memory", "buying_guide", "Tablet memory buying guide", null,
                    "For note-taking and mainstream study scenarios, 8GB memory is usually enough. 12GB memory is more useful for heavy multitasking, larger creative apps, and longer lifecycle expectations.",
                    List.of("buying-guide", "memory", "study", "notes")),
            chunk("guide-education", "education_guide", "Student tablet selection guide", null,
                    "For students, prioritize note-taking support, battery life, portability, and price fit. A lighter tablet with notes and study positioning is often a better match than a heavier flagship device.",
                    List.of("education", "study", "notes", "battery", "budget")),
            chunk("guide-budget", "buying_guide", "Budget tablet recommendation guide", null,
                    "Within a 3000 to 4000 RMB budget, balanced productivity tablets with notes or office tags often offer the best trade-off between study use and overall value.",
                    List.of("buying-guide", "budget", "tablet", "value")),
            chunk("after-sales", "faq", "Tablet after-sales FAQ", null,
                    "For after-sales requests, first confirm order number, return window, accessory completeness, and device condition before routing to return, warranty, or repair flows.",
                    List.of("faq", "after-sales", "return", "warranty"))
    );

    private final CopyOnWriteArrayList<KnowledgeChunkView> ingestedChunks = new CopyOnWriteArrayList<>();

    public List<KnowledgeChunkView> baseChunks() {
        List<KnowledgeChunkView> chunks = new ArrayList<>(BASE_CHUNKS);
        chunks.addAll(ingestedChunks);
        return chunks;
    }

    public void upsertIngested(List<KnowledgeChunkView> chunks, String chunkIdPrefix) {
        deleteByChunkIdPrefix(chunkIdPrefix);
        ingestedChunks.addAll(chunks == null ? List.of() : chunks);
    }

    public int deleteByChunkIdPrefix(String chunkIdPrefix) {
        if (chunkIdPrefix == null || chunkIdPrefix.isBlank()) {
            return 0;
        }
        int before = ingestedChunks.size();
        ingestedChunks.removeIf(chunk -> chunk.getChunkId() != null && chunk.getChunkId().startsWith(chunkIdPrefix));
        return before - ingestedChunks.size();
    }

    public String searchableText(KnowledgeChunkView chunk) {
        return chunk.getTitle() + " " + chunk.getContent() + " " + String.join(" ", chunk.getTags() == null ? List.of() : chunk.getTags());
    }

    private static KnowledgeChunkView chunk(
            String chunkId,
            String sourceType,
            String title,
            String productId,
            String content,
            List<String> tags) {
        return KnowledgeChunkView.builder()
                .chunkId(chunkId)
                .sourceType(sourceType)
                .title(title)
                .productId(productId)
                .content(content)
                .tags(tags)
                .score(0.0)
                .build();
    }
}
