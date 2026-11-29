package com.store.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Translates or transliterates English grocery product names into Tamil script
 * so Tamil-reading staff can read and search every product seamlessly.
 */
@Service
public class ProductTranslationService {

    private static final Logger log = LoggerFactory.getLogger(ProductTranslationService.class);
    private static final Map<String, String> DICTIONARY = buildDictionary();

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Value("${app.groq.api-key:}")
    private String groqApiKey;

    @Value("${app.groq.model:openai/gpt-oss-20b}")
    private String groqModel;

    public ProductTranslationService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    public String translateToTamil(String englishName) {
        if (englishName == null || englishName.isBlank()) {
            return null;
        }
        String trimmed = englishName.trim();
        if (containsTamil(trimmed)) {
            return trimmed;
        }

        String normalized = trimmed.toLowerCase(Locale.ROOT);
        if (DICTIONARY.containsKey(normalized)) {
            return DICTIONARY.get(normalized);
        }

        if (groqApiKey != null && !groqApiKey.isBlank()) {
            String groqResult = translateViaGroq(trimmed);
            if (groqResult != null && !groqResult.isBlank()) {
                return groqResult;
            }
        }

        return translateByTokens(trimmed);
    }

    private boolean containsTamil(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u0B80' && c <= '\u0BFF') {
                return true;
            }
        }
        return false;
    }

    private String translateViaGroq(String englishName) {
        try {
            Map<String, Object> systemMsg = new LinkedHashMap<String, Object>();
            systemMsg.put("role", "system");
            systemMsg.put("content",
                    "Translate or transliterate the given grocery product name into Tamil script. " +
                    "Preserve numbers, weights, and pack sizes (e.g. 5*5, 500g). " +
                    "Reply with ONLY the Tamil product name and nothing else.");

            Map<String, Object> userMsg = new LinkedHashMap<String, Object>();
            userMsg.put("role", "user");
            userMsg.put("content", englishName);

            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("model", groqModel);
            body.put("temperature", 0.1);
            body.put("max_tokens", 60);
            body.put("messages", new Object[]{systemMsg, userMsg});

            String jsonBody = objectMapper.writeValueAsString(body);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.groq.com/openai/v1/chat/completions"))
                    .header("Authorization", "Bearer " + groqApiKey.trim())
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(4))
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                JsonNode content = root.path("choices").path(0).path("message").path("content");
                if (!content.isMissingNode() && !content.isNull()) {
                    String translated = content.asText().trim();
                    if (!translated.isEmpty() && translated.length() <= 250) {
                        return translated;
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Groq Tamil translation skipped for '{}': {}", englishName, e.getMessage());
        }
        return null;
    }

    private String translateByTokens(String text) {
        String[] parts = text.split("\\s+");
        StringBuilder out = new StringBuilder();
        boolean anyTranslated = false;

        for (int i = 0; i < parts.length; i++) {
            String token = parts[i];
            String lower = token.toLowerCase(Locale.ROOT);
            String mapped = DICTIONARY.get(lower);
            if (mapped == null && lower.contains("-")) {
                String[] sub = lower.split("-");
                StringBuilder subOut = new StringBuilder();
                boolean subMatched = false;
                for (int j = 0; j < sub.length; j++) {
                    String sm = DICTIONARY.get(sub[j]);
                    if (sm != null) {
                        subOut.append(sm);
                        subMatched = true;
                    } else {
                        subOut.append(parts[i].split("-").length > j ? parts[i].split("-")[j] : sub[j]);
                    }
                    if (j < sub.length - 1) {
                        subOut.append(" ");
                    }
                }
                if (subMatched) {
                    mapped = subOut.toString();
                }
            }

            if (mapped != null) {
                out.append(mapped);
                anyTranslated = true;
            } else {
                out.append(token);
            }
            if (i < parts.length - 1) {
                out.append(" ");
            }
        }

        return anyTranslated ? out.toString() : null;
    }

    private static Map<String, String> buildDictionary() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        // Common brands & products seen in store
        m.put("bru", "ப்ரூ காபி");
        m.put("sunrise", "சன்ரைஸ் காபி");
        m.put("boost", "பூஸ்ட்");
        m.put("3 roses", "3 ரோசஸ் டீ");
        m.put("roses", "ரோசஸ்");
        m.put("natural", "நேச்சுரல்");
        m.put("care", "கேர்");
        m.put("natural care", "நேச்சுரல் கேர்");
        m.put("3 roses-natural care", "3 ரோசஸ் நேச்சுரல் கேர்");
        m.put("cover", "கவர்");
        m.put("horlicks", "ஹார்லிக்ஸ்");
        m.put("complan", "காம்ப்ளான்");
        m.put("maggi", "மேகி");
        m.put("colgate", "கோல்கேட்");
        m.put("pepsodent", "பெப்சோடென்ட்");
        m.put("hamam", "ஹமாம் சோப்பு");
        m.put("lux", "லக்ஸ் சோப்பு");
        m.put("lifebuoy", "லைஃப்பாய் சோப்பு");
        m.put("dettol", "டெட்டால்");
        m.put("vim", "விம்");
        m.put("rin", "ரின்");
        m.put("surf", "சர்ஃப்");
        m.put("surf excel", "சர்ஃப் எக்ஸெல்");
        m.put("tide", "டைட்");
        m.put("ariel", "ஏரியல்");
        m.put("britannia", "பிரிட்டானியா");
        m.put("parle", "பார்லே");
        m.put("good day", "குட் டே பிஸ்கட்");
        m.put("marie", "மேரி பிஸ்கட்");
        m.put("lays", "லேஸ்");
        m.put("kurkure", "குர்குரே");

        // Core groceries
        m.put("milk", "பால்");
        m.put("green milk", "பச்சை பால்");
        m.put("curd", "தயிர்");
        m.put("butter", "வெண்ணெய்");
        m.put("ghee", "நெய்");
        m.put("egg", "முட்டை");
        m.put("eggs", "முட்டை");
        m.put("rice", "அரிசி");
        m.put("sugar", "சர்க்கரை");
        m.put("salt", "உப்பு");
        m.put("tea", "தேநீர்");
        m.put("coffee", "காபி");
        m.put("oil", "எண்ணெய்");
        m.put("coconut oil", "தேங்காய் எண்ணெய்");
        m.put("sunflower oil", "சூரியகாந்தி எண்ணெய்");
        m.put("gingelly oil", "நல்லெண்ணெய்");
        m.put("groundnut oil", "கடலை எண்ணெய்");
        m.put("dal", "பருப்பு");
        m.put("toor dal", "துவரம் பருப்பு");
        m.put("urad dal", "உளுந்தம் பருப்பு");
        m.put("moong dal", "பாசிப் பருப்பு");
        m.put("chana dal", "கடலைப் பருப்பு");
        m.put("atta", "கோதுமை மாவு");
        m.put("wheat flour", "கோதுமை மாவு");
        m.put("maida", "மைதா");
        m.put("rava", "ரவை");
        m.put("bread", "ரொட்டி");
        m.put("milk bread", "பால் ரொட்டி");
        m.put("biscuit", "பிஸ்கட்");
        m.put("soap", "சோப்பு");
        m.put("shampoo", "ஷாம்பூ");
        m.put("toothpaste", "பற்பசை");
        m.put("toothbrush", "பல் துலக்கி");
        m.put("water", "தண்ணீர்");
        m.put("tomato", "தக்காளி");
        m.put("onion", "வெங்காயம்");
        m.put("potato", "உருளைக்கிழங்கு");
        m.put("garlic", "பூண்டு");
        m.put("ginger", "இஞ்சி");
        m.put("chilli", "மிளகாய்");
        m.put("turmeric", "மஞ்சள்");
        m.put("pepper", "மிளகு");
        m.put("cumin", "சீரகம்");
        m.put("mustard", "கடுகு");
        m.put("coriander", "மல்லி");
        m.put("tamarind", "புளி");
        m.put("jaggery", "வெல்லம்");
        m.put("noodles", "நூடுல்ஸ்");
        m.put("chocolate", "சாக்லேட்");
        m.put("juice", "பழச்சாறு");
        m.put("candle", "மெழுகுவர்த்தி");
        m.put("matchbox", "தீப்பெட்டி");
        return m;
    }
}
