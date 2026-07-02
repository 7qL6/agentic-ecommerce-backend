package com.ecommerce.service;

import com.ecommerce.model.Product;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
public class ProductCatalogService {

    private static final Map<String, String> CATEGORY_ALIASES = createCategoryAliases();

    private static final List<Product> PRODUCTS = List.of(
            Product.builder().productId("P001").name("iPhone 16 Pro").category("smartphone").price(7999).brand("Apple").sellerId("S01").stock(500).tags(List.of("flagship", "new")).build(),
            Product.builder().productId("P002").name("Huawei Mate 70").category("smartphone").price(5999).brand("Huawei").sellerId("S02").stock(300).tags(List.of("flagship", "domestic")).build(),
            Product.builder().productId("P003").name("AirPods Pro 3").category("headphones").price(1899).brand("Apple").sellerId("S01").stock(1000).tags(List.of("noise_canceling", "wireless")).build(),
            Product.builder().productId("P004").name("Sony WH-1000XM6").category("headphones").price(2499).brand("Sony").sellerId("S03").stock(200).tags(List.of("over_ear", "noise_canceling")).build(),
            Product.builder().productId("P005").name("iPad Air M3").category("tablet").price(4799).brand("Apple").sellerId("S01").stock(400).tags(List.of("study", "office", "notes")).build(),
            Product.builder().productId("P006").name("Xiaomi Pad 7 Pro").category("tablet").price(2499).brand("Xiaomi").sellerId("S04").stock(600).tags(List.of("value", "entertainment")).build(),
            Product.builder().productId("P007").name("Anker 140W Charger").category("accessory").price(399).brand("Anker").sellerId("S05").stock(2000).tags(List.of("fast_charge", "portable")).build(),
            Product.builder().productId("P008").name("Aurora X Laptop").category("laptop").price(6999).brand("Aurora").sellerId("S06").stock(150).tags(List.of("gaming", "performance")).build(),
            Product.builder().productId("P009").name("Dell U2724D Monitor").category("monitor").price(3299).brand("Dell").sellerId("S07").stock(80).tags(List.of("2k", "office")).build(),
            Product.builder().productId("P010").name("Logitech MX Master 3S").category("accessory").price(749).brand("Logitech").sellerId("S08").stock(500).tags(List.of("wireless", "office")).build(),
            Product.builder().productId("P011").name("iPad Mini A17").category("tablet").price(3499).brand("Apple").sellerId("S01").stock(280).tags(List.of("portable", "study", "notes")).build(),
            Product.builder().productId("P012").name("Huawei MatePad Air").category("tablet").price(2899).brand("Huawei").sellerId("S02").stock(360).tags(List.of("office", "value", "notes")).build()
    );

    public List<Product> getCatalog() {
        return PRODUCTS;
    }

    public List<Product> search(String category, Double priceMin, Double priceMax, String preferredBrand, Integer limit) {
        int resolvedLimit = limit == null || limit < 1 ? 5 : Math.min(limit, 10);
        String normalizedCategory = normalize(category);
        String normalizedBrand = normalize(preferredBrand);

        return PRODUCTS.stream()
                .filter(product -> normalizedCategory.isBlank() || normalizedCategory.equals(normalize(product.getCategory())))
                .filter(product -> normalizedBrand.isBlank() || normalizedBrand.equals(normalize(product.getBrand())))
                .filter(product -> priceMin == null || product.getPrice() >= priceMin)
                .filter(product -> priceMax == null || product.getPrice() <= priceMax)
                .sorted((left, right) -> {
                    int stockCompare = Integer.compare(right.getStock(), left.getStock());
                    if (stockCompare != 0) {
                        return stockCompare;
                    }
                    return Double.compare(left.getPrice(), right.getPrice());
                })
                .limit(resolvedLimit)
                .toList();
    }

    public List<Product> getByIds(List<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }
        return PRODUCTS.stream()
                .filter(product -> productIds.contains(product.getProductId()))
                .toList();
    }

    public Product getById(String productId) {
        return PRODUCTS.stream()
                .filter(product -> Objects.equals(productId, product.getProductId()))
                .findFirst()
                .orElse(null);
    }

    private String normalize(String value) {
        if (value == null) {
            return "";
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return CATEGORY_ALIASES.getOrDefault(normalized, normalized);
    }

    private static Map<String, String> createCategoryAliases() {
        Map<String, String> aliases = new LinkedHashMap<>();
        aliases.put("平板", "tablet");
        aliases.put("平板电脑", "tablet");
        aliases.put("tablet", "tablet");
        aliases.put("手机", "smartphone");
        aliases.put("智能手机", "smartphone");
        aliases.put("smartphone", "smartphone");
        aliases.put("耳机", "headphones");
        aliases.put("头戴式耳机", "headphones");
        aliases.put("headphones", "headphones");
        aliases.put("配件", "accessory");
        aliases.put("充电器", "accessory");
        aliases.put("accessory", "accessory");
        aliases.put("笔记本", "laptop");
        aliases.put("笔记本电脑", "laptop");
        aliases.put("laptop", "laptop");
        aliases.put("显示器", "monitor");
        aliases.put("monitor", "monitor");
        return aliases;
    }
}
