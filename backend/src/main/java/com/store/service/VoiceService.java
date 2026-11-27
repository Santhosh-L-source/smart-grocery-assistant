package com.store.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.store.dto.PriceUpdateRequest;
import com.store.dto.ProductResponse;
import com.store.dto.VoiceBillingResponse;
import com.store.dto.VoiceConfirmRequest;
import com.store.dto.VoiceParseRequest;
import com.store.dto.VoiceParseResponse;
import com.store.dto.VoiceProductParseResponse;
import com.store.entity.Product;
import com.store.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

@Service
public class VoiceService {

    private static final Logger log = LoggerFactory.getLogger(VoiceService.class);

    private final ProductRepository productRepository;
    private final PriceHistoryService priceHistoryService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Value("${app.groq.api-key:}")
    private String groqApiKey;

    @Value("${app.groq.model:openai/gpt-oss-20b}")
    private String groqModel;

    public VoiceService(ProductRepository productRepository,
                        PriceHistoryService priceHistoryService,
                        ObjectMapper objectMapper) {
        this.productRepository = productRepository;
        this.priceHistoryService = priceHistoryService;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    public VoiceParseResponse parseVoiceCommand(VoiceParseRequest request) {
        String transcript = request != null ? request.getTranscript() : null;
        if (transcript == null || transcript.isBlank()) {
            return VoiceParseResponse.builder()
                    .message("No voice command detected. Please try again or use manual update.")
                    .ambiguous(true)
                    .build();
        }

        String productName = null;
        BigDecimal newPrice = null;
        String unit = null;
        String action = "UPDATE_PRICE";

        if (groqApiKey != null && !groqApiKey.isBlank()) {
            try {
                String groqResponse = callGroq(transcript);
                JsonNode parsed = objectMapper.readTree(groqResponse);
                if (parsed.has("productName") && !parsed.get("productName").isNull()) {
                    productName = parsed.get("productName").asText();
                }
                if (parsed.has("newPrice") && !parsed.get("newPrice").isNull()) {
                    newPrice = new BigDecimal(parsed.get("newPrice").asText());
                }
                if (parsed.has("unit") && !parsed.get("unit").isNull()) {
                    unit = parsed.get("unit").asText();
                }
                if (parsed.has("action") && !parsed.get("action").isNull()) {
                    action = parsed.get("action").asText();
                }
            } catch (Exception e) {
                log.warn("Groq API call failed, falling back to local NLP parser: {}", e.getMessage());
            }
        }

        // If Groq is not configured or failed to parse, use local semantic/regex fallback parser
        if (productName == null || newPrice == null) {
            ParsedLocal local = parseLocally(transcript);
            if (local != null) {
                productName = local.productName();
                newPrice = local.newPrice();
                unit = local.unit();
            }
        }

        if (productName == null || newPrice == null) {
            return VoiceParseResponse.builder()
                    .message("Could not understand the command. Please try again or use manual update.")
                    .ambiguous(true)
                    .build();
        }

        if (newPrice.compareTo(BigDecimal.ZERO) <= 0) {
            return VoiceParseResponse.builder()
                    .message("Invalid price. Price must be greater than zero.")
                    .ambiguous(true)
                    .build();
        }

        List<Product> matches = productRepository
                .search(productName, PageRequest.of(0, 10))
                .getContent();

        if (matches.isEmpty()) {
            boolean isAddIntent = transcript.toLowerCase().matches(".*(?:add|create|new|புதிய).*") || "ADD_PRODUCT".equalsIgnoreCase(action);
            return VoiceParseResponse.builder()
                    .productName(productName)
                    .newPrice(newPrice)
                    .unit(unit)
                    .action(isAddIntent ? "ADD_PRODUCT" : action)
                    .message("No product found matching '" + productName + "'." + (isAddIntent ? " Would you like to add it as a new product?" : ""))
                    .ambiguous(true)
                    .build();
        }

        Product exactMatch = null;
        for (Product p : matches) {
            if (p.getName().equalsIgnoreCase(productName)) {
                exactMatch = p;
                break;
            }
        }

        if (matches.size() == 1 || exactMatch != null) {
            Product product = exactMatch != null ? exactMatch : matches.get(0);
            return VoiceParseResponse.builder()
                    .productName(productName)
                    .newPrice(newPrice)
                    .unit(unit)
                    .action(action)
                    .productId(product.getId())
                    .currentPrice(product.getSellingPrice())
                    .ambiguous(false)
                    .message("Update " + product.getName() + " price from ₹" +
                            product.getSellingPrice() + " to ₹" + newPrice + "?")
                    .build();
        }

        List<VoiceParseResponse.ProductMatch> productMatches = new java.util.ArrayList<>();
        for (Product p : matches) {
            productMatches.add(VoiceParseResponse.ProductMatch.builder()
                    .id(p.getId())
                    .name(p.getName())
                    .currentPrice(p.getSellingPrice())
                    .build());
        }

        return VoiceParseResponse.builder()
                .productName(productName)
                .newPrice(newPrice)
                .unit(unit)
                .action(action)
                .ambiguous(true)
                .message("Multiple products found. Please select one.")
                .matches(productMatches)
                .build();
    }

    private static final java.util.Map<String, String> TAMIL_TRANSLATIONS = java.util.Map.ofEntries(
            java.util.Map.entry("முட்டை", "Egg"),
            java.util.Map.entry("muttai", "Egg"),
            java.util.Map.entry("அரிசி", "Rice"),
            java.util.Map.entry("arisi", "Rice"),
            java.util.Map.entry("தக்காளி", "Tomato"),
            java.util.Map.entry("thakkali", "Tomato"),
            java.util.Map.entry("பச்சை பால்", "Green Milk"),
            java.util.Map.entry("pachai paal", "Green Milk"),
            java.util.Map.entry("green paal", "Green Milk"),
            java.util.Map.entry("நீல பால்", "Blue Milk"),
            java.util.Map.entry("neela paal", "Blue Milk"),
            java.util.Map.entry("blue paal", "Blue Milk"),
            java.util.Map.entry("வெங்காயம்", "Onion"),
            java.util.Map.entry("vengayam", "Onion"),
            java.util.Map.entry("பால்", "Milk"),
            java.util.Map.entry("paal", "Milk"),
            java.util.Map.entry("சர்க்கரை", "Sugar"),
            java.util.Map.entry("sarkkarai", "Sugar"),
            java.util.Map.entry("பருப்பு", "Dal"),
            java.util.Map.entry("paruppu", "Dal"),
            java.util.Map.entry("எண்ணெய்", "Oil"),
            java.util.Map.entry("ennai", "Oil"),
            java.util.Map.entry("கோதுமை மாவு", "Wheat Flour"),
            java.util.Map.entry("ஆட்டா", "Atta"),
            java.util.Map.entry("atta", "Atta"),
            java.util.Map.entry("பிரெட்", "Bread"),
            java.util.Map.entry("bread", "Bread"),
            java.util.Map.entry("பிஸ்கட்", "Biscuit"),
            java.util.Map.entry("biscuit", "Biscuit"),
            java.util.Map.entry("நெய்", "Ghee"),
            java.util.Map.entry("ghee", "Ghee"),
            java.util.Map.entry("உப்பு", "Salt"),
            java.util.Map.entry("uppu", "Salt"),
            java.util.Map.entry("டீ தூள்", "Tea Powder"),
            java.util.Map.entry("காபி தூள்", "Coffee Powder"),
            java.util.Map.entry("சோப்", "Soap"),
            java.util.Map.entry("ஷாம்பு", "Shampoo")
    );

    private record ParsedLocal(String productName, BigDecimal newPrice, String unit) {}

    private ParsedLocal parseLocally(String transcript) {
        if (transcript == null || transcript.isBlank()) {
            return null;
        }

        String text = transcript.trim().replaceAll("\\.$", "");

        // 1. Extract Unit
        String unit = null;
        var unitPattern = java.util.regex.Pattern.compile("(?i)(?:per|/|ஒரு)?\\s*(kg|kilo|litre|liter|piece|pack|dozen|gram|gm|ml|கிலோ|லிட்டர்|பாக்கெட்|டஜன்)");
        var unitMatcher = unitPattern.matcher(text);
        if (unitMatcher.find()) {
            String rawUnit = unitMatcher.group(1).toLowerCase();
            unit = switch (rawUnit) {
                case "கிலோ" -> "kg";
                case "லிட்டர்" -> "litre";
                case "பாக்கெட்" -> "pack";
                case "டஜன்" -> "dozen";
                default -> rawUnit;
            };
            text = text.substring(0, unitMatcher.start()) + text.substring(unitMatcher.end());
        }

        // 2. Extract Price
        BigDecimal price = null;
        var pricePattern = java.util.regex.Pattern.compile("(?i)(?:increased\\s+to|decreased\\s+to|rate\\s+is|price\\s+to|rate\\s+to|price\\s+is|to|is|விலை|ரேட்|vilai|rate)?\\s*(?:₹|rs\\.?|rupees?|ரூபாய்|ரூ\\.?|roobai)?\\s*(\\d+(?:\\.\\d+)?)\\s*(?:rupees?|rs\\.?|ரூபாய்|ரூ\\.?|roobai)?\\s*(?:today|இன்னைக்கு|இன்று|ஆக்குங்க|மாற்றுங்கள்|உயர்ந்தது|குறைந்தது)?$");
        var priceMatcher = pricePattern.matcher(text);
        if (priceMatcher.find()) {
            try {
                price = new BigDecimal(priceMatcher.group(1));
                text = text.substring(0, priceMatcher.start()).trim();
            } catch (Exception ignored) {
            }
        }

        if (price == null) {
            var anyPricePattern = java.util.regex.Pattern.compile("(?i)(?:₹|rs\\.?|rupees?|ரூபாய்|ரூ\\.?|roobai)\\s*(\\d+(?:\\.\\d+)?)|(\\d+(?:\\.\\d+)?)\\s*(?:rupees?|rs\\.?|ரூபாய்|ரூ\\.?|roobai)");
            var anyPriceMatcher = anyPricePattern.matcher(text);
            if (anyPriceMatcher.find()) {
                String val = anyPriceMatcher.group(1) != null ? anyPriceMatcher.group(1) : anyPriceMatcher.group(2);
                try {
                    price = new BigDecimal(val);
                    text = (text.substring(0, anyPriceMatcher.start()) + " " + text.substring(anyPriceMatcher.end())).trim();
                } catch (Exception ignored) {
                }
            }
        }

        if (price == null) {
            return null;
        }

        // 3. Clean up product name
        String cleaned = text.replaceAll("(?i)^(?:update|change|set|please|could\\s+you)\\s+", "")
                .replaceAll("(?i)^the\\s+", "")
                .replaceAll("(?i)\\s+(?:price|rate|விலை|ரேட்|vilai|rate)\\s*$", "")
                .replaceAll("(?i)^(?:price|rate|விலை|ரேட்|vilai|rate)\\s+of\\s+", "")
                .replaceAll("(?i)\\s+(?:இன்னைக்கு|இன்று|today)\\s*$", "")
                .trim();

        if (cleaned.isBlank()) {
            return null;
        }

        // Check Tamil translations (exact match first, then longest matching phrase)
        boolean translated = false;
        for (var entry : TAMIL_TRANSLATIONS.entrySet()) {
            if (cleaned.equalsIgnoreCase(entry.getKey())) {
                cleaned = entry.getValue();
                translated = true;
                break;
            }
        }
        if (!translated) {
            String bestKey = null;
            String bestVal = null;
            for (var entry : TAMIL_TRANSLATIONS.entrySet()) {
                String k = entry.getKey();
                if (cleaned.toLowerCase().contains(k.toLowerCase())) {
                    if (bestKey == null || k.length() > bestKey.length()) {
                        bestKey = k;
                        bestVal = entry.getValue();
                    }
                }
            }
            if (bestVal != null) {
                cleaned = bestVal;
            }
        }

        return new ParsedLocal(cleaned, price, unit);
    }

    public ProductResponse confirmPriceUpdate(VoiceConfirmRequest request, String username) {
        PriceUpdateRequest priceRequest = new PriceUpdateRequest();
        priceRequest.setNewPrice(request.getNewPrice());
        priceRequest.setUpdateSource("VOICE");
        return priceHistoryService.updatePrice(request.getProductId(), priceRequest, username);
    }

    private String callGroq(String transcript) throws Exception {
        String prompt = """
                You are a bilingual store price assistant for an Indian grocery store supporting both English and Tamil (both Tamil script and Tanglish / romanized Tamil).
                Parse the voice command and extract:
                1. productName: The product name in English matching store catalog items (e.g., 'முட்டை'/'muttai' -> 'Egg', 'அரிசி'/'arisi' -> 'Rice', 'தக்காளி'/'thakkali' -> 'Tomato', 'பச்சை பால்'/'pachai paal' -> 'Green Milk', 'நீல பால்'/'neela paal' -> 'Blue Milk', 'வெங்காயம்'/'vengayam' -> 'Onion', 'பால்'/'paal' -> 'Milk', 'சர்க்கரை'/'sarkkarai' -> 'Sugar').
                2. newPrice: Numeric price (e.g. "8.00" or "65")
                3. unit: Unit in English ('kg', 'litre', 'piece', 'pack', 'dozen', etc.) or null if not mentioned
                4. action: "UPDATE_PRICE" or "ADD_PRODUCT" (if user asks to create or add a new product)

                Respond ONLY with valid JSON, no markdown, no explanation.
                Example: {"productName": "Green Milk", "newPrice": "25.00", "unit": null, "action": "UPDATE_PRICE"}

                Voice command: "%s"
                """.formatted(transcript);

        var messages = List.of(
                java.util.Map.of("role", "system", "content", "You are a helpful store assistant that outputs ONLY valid JSON."),
                java.util.Map.of("role", "user", "content", prompt)
        );
        var body = java.util.Map.of(
                "model", groqModel,
                "messages", messages,
                "temperature", 0.1,
                "response_format", java.util.Map.of("type", "json_object")
        );

        String requestBody = objectMapper.writeValueAsString(body);

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create("https://api.groq.com/openai/v1/chat/completions"))
                .timeout(Duration.ofSeconds(4))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + groqApiKey)
                .header("User-Agent", "GroceryStore/1.0")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() >= 400) {
            throw new RuntimeException("Groq API returned HTTP " + response.statusCode());
        }

        JsonNode root = objectMapper.readTree(response.body());
        String text = root.at("/choices/0/message/content").asText();

        if (text.startsWith("```")) {
            text = text.replaceAll("```json\\s*", "").replaceAll("```\\s*", "").trim();
        }

        return text;
    }

    public VoiceBillingResponse parseVoiceBillingCommand(VoiceParseRequest request) {
        String transcript = request != null ? request.getTranscript() : null;
        if (transcript == null || transcript.isBlank()) {
            return VoiceBillingResponse.builder()
                    .message("No voice command detected.")
                    .ambiguous(true)
                    .build();
        }

        String productName = null;
        BigDecimal quantity = BigDecimal.ONE;
        String unit = null;

        if (groqApiKey != null && !groqApiKey.isBlank()) {
            try {
                String groqResponse = callGroqBilling(transcript);
                JsonNode parsed = objectMapper.readTree(groqResponse);
                if (parsed.has("productName") && !parsed.get("productName").isNull()) {
                    productName = parsed.get("productName").asText();
                }
                if (parsed.has("quantity") && !parsed.get("quantity").isNull()) {
                    quantity = new BigDecimal(parsed.get("quantity").asText());
                }
                if (parsed.has("unit") && !parsed.get("unit").isNull()) {
                    unit = parsed.get("unit").asText();
                }
            } catch (Exception e) {
                log.warn("Groq API call for billing failed, falling back to local NLP parser: {}", e.getMessage());
            }
        }

        // If Groq is not configured or failed to parse, use local fallback parser
        if (productName == null) {
            ParsedBillingLocal local = parseBillingLocally(transcript);
            if (local != null) {
                productName = local.productName();
                quantity = local.quantity();
                unit = local.unit();
            }
        }

        if (productName == null) {
            return VoiceBillingResponse.builder()
                    .message("Could not recognize product from '" + transcript + "'.")
                    .ambiguous(true)
                    .build();
        }

        List<Product> matches = productRepository
                .search(productName, PageRequest.of(0, 10))
                .getContent();

        // If no matches and productName ends with 's' (plural), try singular form
        if (matches.isEmpty() && productName.length() > 3 && productName.toLowerCase().endsWith("s") && !productName.toLowerCase().endsWith("ss")) {
            String singular = productName.substring(0, productName.length() - 1);
            matches = productRepository.search(singular, PageRequest.of(0, 10)).getContent();
        }

        if (matches.isEmpty()) {
            return VoiceBillingResponse.builder()
                    .productName(productName)
                    .quantity(quantity)
                    .message("No product found matching '" + productName + "'")
                    .ambiguous(true)
                    .build();
        }

        Product exactMatch = null;
        for (Product p : matches) {
            if (p.getName().equalsIgnoreCase(productName) ||
                    (productName.toLowerCase().endsWith("s") && p.getName().equalsIgnoreCase(productName.substring(0, productName.length() - 1)))) {
                exactMatch = p;
                break;
            }
        }

        if (matches.size() == 1 || exactMatch != null) {
            Product product = exactMatch != null ? exactMatch : matches.get(0);
            return VoiceBillingResponse.builder()
                    .productId(product.getId())
                    .productName(product.getName())
                    .sellingPrice(product.getSellingPrice())
                    .stockQuantity(product.getStockQuantity())
                    .quantity(quantity != null && quantity.compareTo(BigDecimal.ZERO) > 0 ? quantity : BigDecimal.ONE)
                    .unit(product.getUnit() != null ? product.getUnit().name() : unit)
                    .ambiguous(false)
                    .message("Added " + quantity + " x " + product.getName() + " to bill")
                    .build();
        }

        List<VoiceBillingResponse.ProductMatch> productMatches = new java.util.ArrayList<>();
        for (Product p : matches) {
            productMatches.add(VoiceBillingResponse.ProductMatch.builder()
                    .id(p.getId())
                    .name(p.getName())
                    .currentPrice(p.getSellingPrice())
                    .stockQuantity(p.getStockQuantity())
                    .unit(p.getUnit() != null ? p.getUnit().name() : "")
                    .build());
        }

        return VoiceBillingResponse.builder()
                .productName(productName)
                .quantity(quantity)
                .ambiguous(true)
                .message("Multiple products found. Please select one.")
                .matches(productMatches)
                .build();
    }

    private String callGroqBilling(String transcript) throws Exception {
        String prompt = """
                You are a grocery store billing assistant supporting English and Tamil (script and Tanglish).
                The cashier is speaking items to add to the customer's cart.
                Parse the voice command and extract:
                1. productName: English name of the grocery item (e.g. 'முட்டை'/'muttai' -> 'Egg', 'அரிசி'/'arisi' -> 'Rice', 'தக்காளி'/'thakkali' -> 'Tomato', 'பச்சை பால்'/'green milk' -> 'Green Milk', 'நீல பால்'/'blue milk' -> 'Blue Milk', 'வெங்காயம்' -> 'Onion', 'பால்' -> 'Milk')
                2. quantity: numeric quantity to add (e.g. 1, 2, 5, 0.5, 10). If not specified, default to 1.
                3. unit: unit if mentioned (kg, piece, pack, litre, etc.) or null

                Respond ONLY with valid JSON.
                Example: {"productName": "Egg", "quantity": 2, "unit": "piece"}

                Voice command: "%s"
                """.formatted(transcript);

        var messages = List.of(
                java.util.Map.of("role", "system", "content", "You are a helpful billing assistant that outputs ONLY valid JSON."),
                java.util.Map.of("role", "user", "content", prompt)
        );
        var body = java.util.Map.of(
                "model", groqModel,
                "messages", messages,
                "temperature", 0.1,
                "response_format", java.util.Map.of("type", "json_object")
        );

        String requestBody = objectMapper.writeValueAsString(body);

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create("https://api.groq.com/openai/v1/chat/completions"))
                .timeout(Duration.ofSeconds(4))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + groqApiKey)
                .header("User-Agent", "GroceryStore/1.0")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() >= 400) {
            throw new RuntimeException("Groq API returned HTTP " + response.statusCode());
        }

        JsonNode root = objectMapper.readTree(response.body());
        String text = root.at("/choices/0/message/content").asText();

        if (text.startsWith("```")) {
            text = text.replaceAll("```json\\s*", "").replaceAll("```\\s*", "").trim();
        }

        return text;
    }

    private record ParsedBillingLocal(String productName, BigDecimal quantity, String unit) {}

    private ParsedBillingLocal parseBillingLocally(String transcript) {
        if (transcript == null || transcript.isBlank()) {
            return null;
        }

        String text = transcript.trim().replaceAll("\\.$", "");

        // 1. Extract Unit
        String unit = null;
        var unitPattern = java.util.regex.Pattern.compile("(?i)(?:per|/|ஒரு)?\\s*(kg|kilo|litre|liter|piece|pack|packet|packets|dozen|gram|gm|ml|கிலோ|லிட்டர்|பாக்கெட்|டஜன்)");
        var unitMatcher = unitPattern.matcher(text);
        if (unitMatcher.find()) {
            String rawUnit = unitMatcher.group(1).toLowerCase();
            unit = switch (rawUnit) {
                case "கிலோ" -> "kg";
                case "லிட்டர்" -> "litre";
                case "பாக்கெட்", "packet", "packets" -> "pack";
                case "டஜன்" -> "dozen";
                default -> rawUnit;
            };
            text = text.substring(0, unitMatcher.start()) + text.substring(unitMatcher.end());
        }

        // 2. Extract Quantity
        BigDecimal quantity = BigDecimal.ONE;
        var qtyPattern = java.util.regex.Pattern.compile("(?i)(?:add\\s+)?(\\d+(?:\\.\\d+)?)\\s*(?:packets?\\s+of|packs?\\s+of)?");
        var qtyMatcher = qtyPattern.matcher(text);
        if (qtyMatcher.find()) {
            try {
                quantity = new BigDecimal(qtyMatcher.group(1));
                text = text.substring(0, qtyMatcher.start()) + text.substring(qtyMatcher.end());
            } catch (Exception ignored) {
            }
        }

        // 3. Clean up product name
        String cleaned = text.replaceAll("(?i)^(?:add|put|give|please|ஒரு)\\s+", "")
                .replaceAll("(?i)\\s+(?:please|packet|pack|packets|piece|pieces)$", "")
                .trim();

        if (cleaned.isBlank()) {
            return null;
        }

        // Check Tamil translations (exact match first, then longest matching phrase)
        boolean translated = false;
        for (var entry : TAMIL_TRANSLATIONS.entrySet()) {
            if (cleaned.equalsIgnoreCase(entry.getKey())) {
                cleaned = entry.getValue();
                translated = true;
                break;
            }
        }
        if (!translated) {
            String bestKey = null;
            String bestVal = null;
            for (var entry : TAMIL_TRANSLATIONS.entrySet()) {
                String k = entry.getKey();
                if (cleaned.toLowerCase().contains(k.toLowerCase())) {
                    if (bestKey == null || k.length() > bestKey.length()) {
                        bestKey = k;
                        bestVal = entry.getValue();
                    }
                }
            }
            if (bestVal != null) {
                cleaned = bestVal;
            }
        }

        return new ParsedBillingLocal(cleaned, quantity, unit);
    }

    // =========================================================================
    // VOICE ADD / CREATE NEW PRODUCT INVENTORY (SIMPLIFIED: NO STOCK/DESC NEEDED)
    // =========================================================================

    public VoiceProductParseResponse parseVoiceNewProductCommand(VoiceParseRequest request) {
        String transcript = request != null ? request.getTranscript() : null;
        if (transcript == null || transcript.isBlank()) {
            return VoiceProductParseResponse.builder()
                    .success(false)
                    .message("No voice command detected.")
                    .build();
        }

        String name = null;
        String brand = null;
        String category = null;
        BigDecimal sellingPrice = null;
        String unit = null;

        if (groqApiKey != null && !groqApiKey.isBlank()) {
            try {
                String groqResponse = callGroqNewProduct(transcript);
                JsonNode parsed = objectMapper.readTree(groqResponse);
                if (parsed.has("name") && !parsed.get("name").isNull()) {
                    name = parsed.get("name").asText();
                }
                if (parsed.has("brand") && !parsed.get("brand").isNull()) {
                    brand = parsed.get("brand").asText();
                }
                if (parsed.has("category") && !parsed.get("category").isNull()) {
                    category = parsed.get("category").asText();
                }
                if (parsed.has("sellingPrice") && !parsed.get("sellingPrice").isNull()) {
                    sellingPrice = new BigDecimal(parsed.get("sellingPrice").asText());
                }
                if (parsed.has("unit") && !parsed.get("unit").isNull()) {
                    unit = parsed.get("unit").asText();
                }
            } catch (Exception e) {
                log.warn("Groq API call for new product failed, falling back to local NLP parser: {}", e.getMessage());
            }
        }

        // Local NLP / regex fallback
        if (name == null || sellingPrice == null) {
            ParsedProductLocal local = parseProductLocally(transcript);
            if (local != null) {
                if (name == null) name = local.name();
                if (sellingPrice == null) sellingPrice = local.sellingPrice();
                if (unit == null) unit = local.unit();
                if (category == null) category = local.category();
                if (brand == null) brand = local.brand();
            }
        }

        if (name == null || sellingPrice == null) {
            return VoiceProductParseResponse.builder()
                    .transcript(transcript)
                    .success(false)
                    .message("Could not recognize product name or price from '" + transcript + "'. Please specify product name and price.")
                    .build();
        }

        // Normalize unit to match com.store.enums.Unit
        unit = normalizeUnit(unit, name);

        // Normalize category
        if (category == null || category.isBlank()) {
            category = inferCategory(name);
        }

        return VoiceProductParseResponse.builder()
                .transcript(transcript)
                .name(name)
                .brand(brand)
                .category(category)
                .description(null)
                .barcode(null)
                .sellingPrice(sellingPrice)
                .stockQuantity(BigDecimal.ZERO)
                .unit(unit)
                .success(true)
                .message("Successfully recognized " + name + " (₹" + sellingPrice + ")")
                .build();
    }

    private String callGroqNewProduct(String transcript) throws Exception {
        String prompt = """
                You are a grocery store inventory assistant supporting English and Tamil (both Tamil script and Tanglish / romanized Tamil).
                The store clerk is speaking to add a product to the store catalog.
                They only provide the product name and price (with optional unit, brand, category).
                No need for description or stock.
                Extract:
                1. name: Product name in English (translate Tamil grocery terms e.g., 'முட்டை' -> 'Egg', 'ஆசீர்வாத் கோதுமை மாவு' -> 'Aashirvaad Wheat Flour', 'பால்' -> 'Milk', 'அரிசி' -> 'Rice', 'தக்காளி' -> 'Tomato', 'பருப்பு' -> 'Dal', 'எண்ணெய்' -> 'Oil', 'சர்க்கரை' -> 'Sugar', 'வெங்காயம்' -> 'Onion').
                2. brand: Brand name if mentioned or null.
                3. category: Inventory category ('Groceries', 'Dairy', 'Bakery', 'Beverages', 'Snacks', 'Vegetables', 'Fruits', 'Personal Care', or 'General').
                4. sellingPrice: Numeric selling price (e.g. 45 or 65.50). Required.
                5. unit: One of 'PIECE', 'KG', 'GRAM', 'LITER', 'ML', 'PACK', 'DOZEN'. Translate units: 'kg'/'கிலோ' -> 'KG', 'litre'/'லிட்டர்' -> 'LITER', 'packet'/'பாக்கெட்' -> 'PACK', 'piece' -> 'PIECE', 'dozen'/'டஜன்' -> 'DOZEN'. Default to 'PIECE' or 'KG' depending on the item.

                Respond ONLY with valid JSON, no markdown, no explanation.
                Example: {"name": "Britannia Milk Bread", "brand": "Britannia", "category": "Bakery", "sellingPrice": 45.0, "unit": "PACK"}

                Voice command: "%s"
                """.formatted(transcript);

        var messages = List.of(
                java.util.Map.of("role", "system", "content", "You are a helpful inventory assistant that outputs ONLY valid JSON."),
                java.util.Map.of("role", "user", "content", prompt)
        );
        var body = java.util.Map.of(
                "model", groqModel,
                "messages", messages,
                "temperature", 0.1,
                "response_format", java.util.Map.of("type", "json_object")
        );

        String requestBody = objectMapper.writeValueAsString(body);

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create("https://api.groq.com/openai/v1/chat/completions"))
                .timeout(Duration.ofSeconds(4))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + groqApiKey)
                .header("User-Agent", "GroceryStore/1.0")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() >= 400) {
            throw new RuntimeException("Groq API returned HTTP " + response.statusCode());
        }

        JsonNode root = objectMapper.readTree(response.body());
        String text = root.at("/choices/0/message/content").asText();

        if (text.startsWith("```")) {
            text = text.replaceAll("```json\\s*", "").replaceAll("```\\s*", "").trim();
        }

        return text;
    }

    private record ParsedProductLocal(String name, String brand, String category, BigDecimal sellingPrice, String unit) {}

    private ParsedProductLocal parseProductLocally(String transcript) {
        if (transcript == null || transcript.isBlank()) {
            return null;
        }

        String text = transcript.trim().replaceAll("\\.$", "");

        // 1. Extract Unit
        String unit = null;
        var unitPattern = java.util.regex.Pattern.compile("(?i)(?:unit\\s+)?(kg|kilo|litre|liter|piece|pack|packet|dozen|gram|gm|ml|கிலோ|லிட்டர்|பாக்கெட்|டஜன்)");
        var unitMatcher = unitPattern.matcher(text);
        if (unitMatcher.find()) {
            unit = unitMatcher.group(1).toUpperCase();
            text = text.substring(0, unitMatcher.start()) + " " + text.substring(unitMatcher.end());
        }

        // 2. Extract Price
        BigDecimal price = null;
        var pricePattern = java.util.regex.Pattern.compile("(?i)(?:price|selling\\s*price|rate|விலை|ரேட்|₹|rs\\.?|rupees?|ரூபாய்|ரூ\\.?)\\s*(?:is|=|:)?\\s*(?:₹|rs\\.?|rupees?|ரூபாய்|ரூ\\.?|roobai)?\\s*(\\d+(?:\\.\\d+)?)");
        var priceMatcher = pricePattern.matcher(text);
        if (priceMatcher.find()) {
            try {
                price = new BigDecimal(priceMatcher.group(1));
                text = text.substring(0, priceMatcher.start()) + " " + text.substring(priceMatcher.end());
            } catch (Exception ignored) {
            }
        }

        if (price == null) {
            var anyPricePattern = java.util.regex.Pattern.compile("(?i)(?:₹|rs\\.?|rupees?|ரூபாய்|ரூ\\.?|roobai)\\s*(\\d+(?:\\.\\d+)?)|(\\d+(?:\\.\\d+)?)\\s*(?:rupees?|rs\\.?|ரூபாய்|ரூ\\.?|roobai)?");
            var anyPriceMatcher = anyPricePattern.matcher(text);
            if (anyPriceMatcher.find()) {
                String val = anyPriceMatcher.group(1) != null ? anyPriceMatcher.group(1) : anyPriceMatcher.group(2);
                try {
                    price = new BigDecimal(val);
                    text = text.substring(0, anyPriceMatcher.start()) + " " + text.substring(anyPriceMatcher.end());
                } catch (Exception ignored) {
                }
            }
        }

        // 3. Extract Category if explicitly stated
        String category = null;
        var catPattern = java.util.regex.Pattern.compile("(?i)(?:category|பிரிவு)\\s*(?:is|=|:)?\\s*([a-zA-Z]+)");
        var catMatcher = catPattern.matcher(text);
        if (catMatcher.find()) {
            category = catMatcher.group(1);
            text = text.substring(0, catMatcher.start()) + " " + text.substring(catMatcher.end());
        }

        // 4. Extract Brand if explicitly stated
        String brand = null;
        var brandPattern = java.util.regex.Pattern.compile("(?i)(?:brand|பிராண்ட்)\\s*(?:is|=|:)?\\s*([a-zA-Z]+)");
        var brandMatcher = brandPattern.matcher(text);
        if (brandMatcher.find()) {
            brand = brandMatcher.group(1);
            text = text.substring(0, brandMatcher.start()) + " " + text.substring(brandMatcher.end());
        }

        // Clean up remaining words to form product name
        String cleaned = text.replaceAll("(?i)\\b(?:add|create|new|product|item|புதிய|பொருள்|சேர்|சேர்க்கவும்)\\b", "")
                .replaceAll("(?i)\\b(?:rupees?|rs\\.?|ரூபாய்|ரூ\\.?|roobai|unit|price)\\b", "")
                .replaceAll("\\s+", " ")
                .trim();

        if (cleaned.isBlank()) {
            return null;
        }

        // Check Tamil translations (exact match first, then longest matching phrase)
        boolean translated = false;
        for (var entry : TAMIL_TRANSLATIONS.entrySet()) {
            if (cleaned.equalsIgnoreCase(entry.getKey())) {
                cleaned = entry.getValue();
                translated = true;
                break;
            }
        }
        if (!translated) {
            String bestKey = null;
            String bestVal = null;
            for (var entry : TAMIL_TRANSLATIONS.entrySet()) {
                String k = entry.getKey();
                if (cleaned.toLowerCase().contains(k.toLowerCase())) {
                    if (bestKey == null || k.length() > bestKey.length()) {
                        bestKey = k;
                        bestVal = entry.getValue();
                    }
                }
            }
            if (bestVal != null) {
                cleaned = bestVal;
            }
        }

        return new ParsedProductLocal(cleaned, brand, category, price, unit);
    }

    private String normalizeUnit(String rawUnit, String productName) {
        if (rawUnit != null) {
            String u = rawUnit.trim().toUpperCase();
            if (u.contains("KG") || u.contains("KILO") || u.contains("கிலோ")) return "KG";
            if (u.contains("LITER") || u.contains("LITRE") || u.contains("லிட்டர்")) return "LITER";
            if (u.contains("GRAM") || u.contains("GM")) return "GRAM";
            if (u.contains("ML")) return "ML";
            if (u.contains("PACK") || u.contains("பாக்கெட்")) return "PACK";
            if (u.contains("DOZEN") || u.contains("டஜன்")) return "DOZEN";
            if (u.contains("PIECE") || u.contains("PC") || u.contains("எண்ணிக்கை")) return "PIECE";
        }
        if (productName != null) {
            String lower = productName.toLowerCase();
            if (lower.contains("milk") || lower.contains("oil")) return "LITER";
            if (lower.contains("rice") || lower.contains("flour") || lower.contains("atta") || lower.contains("sugar") || lower.contains("dal")) return "KG";
            if (lower.contains("bread") || lower.contains("biscuit") || lower.contains("chips")) return "PACK";
            if (lower.contains("egg")) return "PIECE";
        }
        return "PIECE";
    }

    private String inferCategory(String productName) {
        if (productName == null) return "Groceries";
        String lower = productName.toLowerCase();
        if (lower.contains("milk") || lower.contains("curd") || lower.contains("paneer") || lower.contains("butter") || lower.contains("cheese")) return "Dairy";
        if (lower.contains("bread") || lower.contains("biscuit") || lower.contains("bun") || lower.contains("cake") || lower.contains("cookies")) return "Bakery";
        if (lower.contains("tomato") || lower.contains("onion") || lower.contains("potato") || lower.contains("carrot") || lower.contains("vegetable")) return "Vegetables";
        if (lower.contains("apple") || lower.contains("banana") || lower.contains("orange") || lower.contains("mango") || lower.contains("fruit")) return "Fruits";
        if (lower.contains("tea") || lower.contains("coffee") || lower.contains("juice") || lower.contains("soda") || lower.contains("drink")) return "Beverages";
        if (lower.contains("soap") || lower.contains("shampoo") || lower.contains("paste") || lower.contains("brush")) return "Personal Care";
        if (lower.contains("chips") || lower.contains("snack") || lower.contains("mixture") || lower.contains("namkeen")) return "Snacks";
        return "Groceries";
    }
}
