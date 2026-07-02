package com.ecommerce.service;

import com.ecommerce.model.AgenticRecommendationRequest;
import com.ecommerce.model.AgenticRecommendationResponse;
import com.ecommerce.model.IntentRecognitionRequest;
import com.ecommerce.model.IntentRecognitionResponse;
import com.ecommerce.model.KnowledgeChunkView;
import com.ecommerce.model.PlannerRouteRequest;
import com.ecommerce.model.PlannerRouteResponse;
import com.ecommerce.model.Product;
import com.ecommerce.model.RagQueryRequest;
import com.ecommerce.model.RagQueryResponse;
import com.ecommerce.model.UserMemoryView;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class PlannerRouterService {

    private static final Pattern BUDGET_PATTERN = Pattern.compile("(\\d{3,5})");
    private static final Set<String> COMPARE_KEYWORDS = Set.of("对比", "比较", "哪个好", "区别", "差别");
    private static final Set<String> DISCOUNT_KEYWORDS = Set.of("优惠", "折扣", "活动", "券", "促销");
    private static final Set<String> AFTER_SALES_KEYWORDS = Set.of("售后", "退货", "换货", "保修", "退款", "发票", "维修");
    private static final Set<String> PURCHASE_KEYWORDS = Set.of("推荐", "购买", "买", "想买", "下单", "入手");
    private static final Set<String> KNOWLEDGE_KEYWORDS = Set.of("参数", "介绍", "适合", "适合吗", "支持", "续航", "屏幕", "配置", "怎么看", "怎么选", "内存", "够用吗");

    private final IntentRecognitionService intentRecognitionService;
    private final UserMemoryService userMemoryService;
    private final AgenticRecommendationService agenticRecommendationService;
    private final ProductCatalogService productCatalogService;
    private final KnowledgeRagService knowledgeRagService;

    public PlannerRouterService(
            IntentRecognitionService intentRecognitionService,
            UserMemoryService userMemoryService,
            AgenticRecommendationService agenticRecommendationService,
            ProductCatalogService productCatalogService,
            KnowledgeRagService knowledgeRagService) {
        this.intentRecognitionService = intentRecognitionService;
        this.userMemoryService = userMemoryService;
        this.agenticRecommendationService = agenticRecommendationService;
        this.productCatalogService = productCatalogService;
        this.knowledgeRagService = knowledgeRagService;
    }

    public PlannerRouteResponse route(PlannerRouteRequest request) {
        IntentRecognitionResponse intent = intentRecognitionService.recognize(IntentRecognitionRequest.builder()
                .queryText(request.getQueryText())
                .scene("planner")
                .build());
        UserMemoryView memory = userMemoryService.getByUserId(request.getUserId());
        String route = resolveRoute(request.getQueryText(), intent);

        PlannerRouteResponse.PlannerRouteResponseBuilder builder = PlannerRouteResponse.builder()
                .userId(request.getUserId())
                .queryText(request.getQueryText())
                .route(route)
                .plannerIntent(intent.getIntent())
                .strategy(intent.getStrategy())
                .memorySnapshot(memory)
                .routeSignals(Map.of(
                        "recognizedIntent", intent.getIntent(),
                        "confidence", intent.getConfidence(),
                        "routingHint", intent.getRoutingHint(),
                        "slots", intent.getSlots()
                ));

        return switch (route) {
            case "COMPARE_PRODUCT" -> buildCompareRoute(builder, request, memory);
            case "SEARCH_DISCOUNT" -> buildDiscountRoute(builder, request, memory, intent);
            case "ASK_PRODUCT_KNOWLEDGE" -> buildKnowledgeRoute(builder, request);
            case "AFTER_SALES" -> buildAfterSalesRoute(builder, request);
            default -> buildBuyRoute(builder, request);
        };
    }

    private PlannerRouteResponse buildBuyRoute(PlannerRouteResponse.PlannerRouteResponseBuilder builder, PlannerRouteRequest request) {
        AgenticRecommendationResponse recommendation = agenticRecommendationService.recommend(AgenticRecommendationRequest.builder()
                .userId(request.getUserId())
                .queryText(request.getQueryText())
                .build());
        return builder
                .plannerReason("Planner detected a purchase intent and routed the request into the recommendation workflow.")
                .recommendation(recommendation)
                .build();
    }

    private PlannerRouteResponse buildCompareRoute(
            PlannerRouteResponse.PlannerRouteResponseBuilder builder,
            PlannerRouteRequest request,
            UserMemoryView memory) {
        List<Product> products = findMentionedProducts(request.getQueryText());
        if (products.size() < 2) {
            String fallbackCategory = memory.getPreferredCategory() == null ? "tablet" : memory.getPreferredCategory();
            products = productCatalogService.search(fallbackCategory, null, memory.getPriceMax(), "", 2);
        }

        String comparisonSummary = products.size() < 2
                ? "The planner recognized a compare intent but did not find enough explicit products, so it prepared the closest candidates from memory and catalog signals."
                : products.stream()
                        .map(product -> product.getName() + " at " + (int) product.getPrice() + " RMB, tags=" + product.getTags())
                        .reduce((left, right) -> left + " | " + right)
                        .orElse("");

        return builder
                .plannerReason("Planner detected explicit comparison language and routed the request into the product comparison workflow.")
                .comparedProducts(products)
                .comparisonSummary(comparisonSummary)
                .build();
    }

    private PlannerRouteResponse buildDiscountRoute(
            PlannerRouteResponse.PlannerRouteResponseBuilder builder,
            PlannerRouteRequest request,
            UserMemoryView memory,
            IntentRecognitionResponse intent) {
        Double budget = extractBudget(request.getQueryText());
        Double maxPrice = budget != null ? budget : memory.getPriceMax();
        String category = extractCategory(intent, memory);

        List<Product> discountProducts = productCatalogService.search(category, 0.0, maxPrice, "", 5).stream()
                .sorted(Comparator
                        .comparing((Product product) -> product.getTags().contains("value") ? 0 : 1)
                        .thenComparing(Product::getPrice))
                .toList();

        return builder
                .plannerReason("Planner detected discount or budget-sensitive language and routed the request into the discount-focused discovery workflow.")
                .discountProducts(discountProducts)
                .discountSummary("Prioritized products within budget, biased toward value-oriented tags and lower prices.")
                .build();
    }

    private PlannerRouteResponse buildKnowledgeRoute(
            PlannerRouteResponse.PlannerRouteResponseBuilder builder,
            PlannerRouteRequest request) {
        List<Product> products = findMentionedProducts(request.getQueryText());
        RagQueryResponse ragResponse = knowledgeRagService.query(RagQueryRequest.builder()
                .queryText(request.getQueryText())
                .topK(3)
                .build());
        List<KnowledgeChunkView> chunks = ragResponse.getRetrievedChunks();
        List<String> references = chunks.stream().map(KnowledgeChunkView::getContent).toList();
        String answer = !references.isEmpty()
                ? ragResponse.getAnswer()
                : (products.isEmpty()
                ? "No direct product knowledge match was found, so the planner recommends clarifying the exact product or feature."
                : products.get(0).getName() + " is the closest matched product, but the current knowledge base has limited detail for this question.");

        return builder
                .plannerReason("Planner detected a product knowledge question and routed the request into the product knowledge workflow.")
                .knowledgeAnswer(answer)
                .retrievedKnowledge(chunks)
                .knowledgeReferences(references)
                .build();
    }

    private PlannerRouteResponse buildAfterSalesRoute(
            PlannerRouteResponse.PlannerRouteResponseBuilder builder,
            PlannerRouteRequest request) {
        String normalized = normalize(request.getQueryText());
        String answer;
        List<String> steps;
        if (normalized.contains("退货") || normalized.contains("退款")) {
            answer = "This request matches the after-sales return/refund workflow. Standard guidance is to confirm order status, eligibility window, and product condition before issuing a return label or refund path.";
            steps = List.of("Confirm the order number and purchase date.", "Check whether the product is within the return window.", "Verify packaging, accessories, and device condition.", "Route the case to return label or refund processing.");
        } else if (normalized.contains("保修") || normalized.contains("维修")) {
            answer = "This request matches the after-sales warranty workflow. Standard guidance is to confirm invoice, serial number, and warranty status before routing to repair or replacement.";
            steps = List.of("Collect invoice or proof of purchase.", "Verify serial number and warranty period.", "Assess whether the issue is covered by warranty.", "Route to repair, replacement, or paid service.");
        } else {
            answer = "This request matches the after-sales support workflow. Standard guidance is to confirm order details first, then route to the correct support branch such as invoice, logistics, return, or warranty.";
            steps = List.of("Collect the order number and user contact info.", "Classify the issue type.", "Check order, delivery, and product status.", "Route to the correct support branch.");
        }

        return builder
                .plannerReason("Planner detected after-sales support language and routed the request into the support FAQ workflow.")
                .afterSalesAnswer(answer)
                .afterSalesSteps(steps)
                .build();
    }

    private String resolveRoute(String queryText, IntentRecognitionResponse intent) {
        String normalized = normalize(queryText);
        boolean purchaseIntent = containsAny(normalized, PURCHASE_KEYWORDS);
        boolean strongKnowledgeQuestion = normalized.contains("还是")
                || normalized.contains("怎么选")
                || normalized.contains("够不够")
                || normalized.contains("够用吗")
                || normalized.contains("适合吗")
                || normalized.contains("gb")
                || normalized.contains("8gb")
                || normalized.contains("12gb");

        if (containsAny(normalized, AFTER_SALES_KEYWORDS)) {
            return "AFTER_SALES";
        }
        if (containsAny(normalized, COMPARE_KEYWORDS)) {
            return "COMPARE_PRODUCT";
        }
        if (containsAny(normalized, DISCOUNT_KEYWORDS)) {
            return "SEARCH_DISCOUNT";
        }
        if (containsAny(normalized, KNOWLEDGE_KEYWORDS)
                && (!purchaseIntent || strongKnowledgeQuestion || normalized.contains("区别"))) {
            return "ASK_PRODUCT_KNOWLEDGE";
        }
        if ("query_experiment".equals(intent.getIntent()) || "query_history".equals(intent.getIntent())) {
            return "ASK_PRODUCT_KNOWLEDGE";
        }
        return "BUY_PRODUCT";
    }

    private List<Product> findMentionedProducts(String queryText) {
        String normalizedQuery = normalize(queryText);
        return productCatalogService.getCatalog().stream()
                .filter(product -> normalizedQuery.contains(normalize(product.getName()))
                        || normalize(product.getName()).contains(normalizedQuery)
                        || normalizedQuery.contains(normalize(product.getBrand())))
                .distinct()
                .limit(4)
                .toList();
    }

    private String extractCategory(IntentRecognitionResponse intent, UserMemoryView memory) {
        Object category = intent.getSlots().get("category");
        if (category instanceof String text && !text.isBlank()) {
            return text;
        }
        return Objects.toString(memory.getPreferredCategory(), "");
    }

    private Double extractBudget(String queryText) {
        Matcher matcher = BUDGET_PATTERN.matcher(queryText);
        if (!matcher.find()) {
            return null;
        }
        return Double.parseDouble(matcher.group(1));
    }

    private boolean containsAny(String text, Set<String> keywords) {
        return keywords.stream().anyMatch(text::contains);
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
