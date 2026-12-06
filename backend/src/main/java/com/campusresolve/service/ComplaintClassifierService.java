package com.campusresolve.service;

import com.campusresolve.domain.model.ComplaintCategory;
import com.campusresolve.exception.ExternalNlpServiceException;
import com.campusresolve.service.contracts.ComplaintClassifier;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure Java intelligent complaint classification & triage engine.
 * Automatically uses AI_API_KEY / GEMINI_API_KEY / OPENAI_API_KEY from `.env` when provided,
 * and seamlessly falls back to the built-in deterministic Java triage engine when offline or unset.
 */
@Service
public class ComplaintClassifierService implements ComplaintClassifier {

    private static final Logger log = LoggerFactory.getLogger(ComplaintClassifierService.class);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String aiApiKey;
    private final String geminiApiKey;
    private final String openAiApiKey;
    private final String aiProvider;
    private final String aiModel;

    public ComplaintClassifierService(
            ObjectMapper objectMapper,
            @Value("${app.ai.api-key:}") String aiApiKey,
            @Value("${app.ai.gemini-api-key:}") String geminiApiKey,
            @Value("${app.ai.openai-api-key:}") String openAiApiKey,
            @Value("${app.ai.provider:auto}") String aiProvider,
            @Value("${app.ai.model:gemini-2.5-flash}") String aiModel) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        this.aiApiKey = cleanKey(aiApiKey);
        this.geminiApiKey = cleanKey(geminiApiKey);
        this.openAiApiKey = cleanKey(openAiApiKey);
        this.aiProvider = aiProvider != null ? aiProvider.trim().toLowerCase(Locale.ROOT) : "auto";
        this.aiModel = (aiModel != null && !aiModel.isBlank()) ? aiModel.trim() : "gemini-2.5-flash";
    }

    @Override
    public ClassificationResult classify(String title, String description, String location) {
        ClassificationResult aiResult = tryExternalAiClassify(title, description, location);
        if (aiResult != null) {
            return aiResult;
        }
        return classifyLocally(title, description, location);
    }

    private ClassificationResult tryExternalAiClassify(String title, String description, String location) {
        if ("local".equals(aiProvider) || "none".equals(aiProvider)) {
            return null;
        }

        String resolvedGeminiKey = !geminiApiKey.isEmpty() ? geminiApiKey
                : (aiApiKey.startsWith("AIza") || "gemini".equals(aiProvider) ? aiApiKey : "");
        String resolvedOpenAiKey = !openAiApiKey.isEmpty() ? openAiApiKey
                : (aiApiKey.startsWith("sk-") || "openai".equals(aiProvider) ? aiApiKey : "");

        if (resolvedGeminiKey.isEmpty() && resolvedOpenAiKey.isEmpty() && !aiApiKey.isEmpty()) {
            resolvedGeminiKey = aiApiKey;
        }

        String prompt = buildTriagePrompt(title, description, location);
        try {
            if (!resolvedGeminiKey.isEmpty() && !"openai".equals(aiProvider)) {
                return callGeminiApi(resolvedGeminiKey, prompt);
            }
            if (!resolvedOpenAiKey.isEmpty()) {
                return callOpenAiApi(resolvedOpenAiKey, prompt);
            }
        } catch (ExternalNlpServiceException ex) {
            log.warn("External NLP classification unavailable ({}); gracefully falling back to local Java triage.", ex.getMessage());
        } catch (Exception ex) {
            log.warn("External NLP request failed ({}); gracefully falling back to local Java triage.", ex.getMessage());
        }
        return null;
    }

    private ClassificationResult callGeminiApi(String apiKey, String prompt) throws Exception {
        String modelName = aiModel.startsWith("gpt-") ? "gemini-2.5-flash" : aiModel;
        String url = "https://generativelanguage.googleapis.com/v1beta/models/" + modelName + ":generateContent";

        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", Map.of("responseMimeType", "application/json", "temperature", 0.1)
        );

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new ExternalNlpServiceException("Gemini API returned HTTP " + response.statusCode());
        }

        JsonNode root = objectMapper.readTree(response.body());
        String rawJson = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
        return parseAiJson(rawJson);
    }

    private ClassificationResult callOpenAiApi(String apiKey, String prompt) throws Exception {
        String modelName = aiModel.startsWith("gemini") ? "gpt-4o-mini" : aiModel;
        Map<String, Object> body = Map.of(
                "model", modelName,
                "temperature", 0.1,
                "response_format", Map.of("type", "json_object"),
                "messages", List.of(
                        Map.of("role", "system", "content", "You are a campus facilities triage engine. Respond strictly in JSON."),
                        Map.of("role", "user", "content", prompt)
                )
        );

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.openai.com/v1/chat/completions"))
                .timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new ExternalNlpServiceException("OpenAI API returned HTTP " + response.statusCode());
        }

        JsonNode root = objectMapper.readTree(response.body());
        String rawJson = root.path("choices").path(0).path("message").path("content").asText("");
        return parseAiJson(rawJson);
    }

    private ClassificationResult parseAiJson(String rawJson) throws Exception {
        if (rawJson == null || rawJson.isBlank()) return null;
        String cleaned = rawJson.trim();
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replaceAll("^```(?:json)?\\s*", "").replaceAll("\\s*```$", "");
        }
        JsonNode node = objectMapper.readTree(cleaned);
        String category = ComplaintCategory.fromLabel(node.path("category").asText("")).getDisplayName();
        String priority = node.path("priority").asText("").trim().toUpperCase(Locale.ROOT);
        if (category.isEmpty() || !List.of("EMERGENCY", "HIGH", "MEDIUM", "LOW").contains(priority)) {
            return null;
        }
        String sla = switch (priority) {
            case "EMERGENCY" -> "30m remaining";
            case "HIGH" -> "2h remaining";
            case "MEDIUM" -> "4h remaining";
            default -> "8h remaining";
        };
        List<String> steps = new ArrayList<>();
        JsonNode stepsNode = node.path("suggestedSteps");
        if (stepsNode.isArray()) {
            for (JsonNode item : stepsNode) {
                if (!item.asText("").isBlank()) {
                    steps.add(item.asText().trim());
                }
            }
        }
        if (steps.isEmpty()) {
            steps = buildSuggestedSteps(category);
        }
        return new ClassificationResult(category, priority, sla, steps);
    }

    private String buildTriagePrompt(String title, String description, String location) {
        return """
                Classify this campus maintenance complaint and return JSON with exact keys:
                {
                  "category": one of ["Electrical", "Plumbing", "IT & AV", "HVAC", "Infrastructure", "General Maintenance"],
                  "priority": one of ["EMERGENCY", "HIGH", "MEDIUM", "LOW"],
                  "suggestedSteps": [3 concise technician diagnostic & repair steps]
                }
                Title: %s
                Location: %s
                Description: %s
                """.formatted(
                title != null ? title : "",
                location != null ? location : "",
                description != null ? description : ""
        );
    }

    private String cleanKey(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.toLowerCase(Locale.ROOT).contains("your_") || trimmed.toLowerCase(Locale.ROOT).contains("replace_with")) {
            return "";
        }
        return trimmed;
    }

    private ClassificationResult classifyLocally(String title, String description, String location) {
        String text = ((title != null ? title : "") + " "
                + (description != null ? description : "") + " "
                + (location != null ? location : "")).toLowerCase(Locale.ROOT);

        String category = detectCategory(text);
        String priority = detectPriority(text);
        String sla = switch (priority) {
            case "EMERGENCY" -> "30m remaining";
            case "HIGH" -> "2h remaining";
            case "MEDIUM" -> "4h remaining";
            default -> "8h remaining";
        };
        List<String> steps = buildSuggestedSteps(category);

        return new ClassificationResult(category, priority, sla, steps);
    }

    private String detectCategory(String text) {
        if (containsAny(text, "smoke", "spark", "transformer", "breaker", "power", "voltage", "wire", "switch", "socket", "electrical", "blackout")) {
            return "Electrical";
        }
        if (containsAny(text, "leak", "clog", "sink", "pipe", "water", "drain", "restroom", "toilet", "faucet", "plumbing", "overflow")) {
            return "Plumbing";
        }
        if (containsAny(text, "projector", "wifi", "network", "hdmi", "audio", "speaker", "mic", "computer", "lab pc", "router", "screen", "av")) {
            return "IT & AV";
        }
        if (containsAny(text, "ac", "hvac", "cooling", "heating", "thermostat", "ventilation", "air conditioning", "chiller")) {
            return "HVAC";
        }
        if (containsAny(text, "handrail", "door", "lock", "window", "chair", "desk", "ceiling", "wall", "stair", "roof", "elevator")) {
            return "Infrastructure";
        }
        return "General Maintenance";
    }

    private String detectPriority(String text) {
        if (containsAny(text, "smoke", "fire", "spark", "explosion", "gas", "flood", "electrocution", "hazard", "emergency", "urgent", "collapse")) {
            return "EMERGENCY";
        }
        if (containsAny(text, "broken", "failed", "failure", "outage", "no power", "postponed", "flickering", "overflow", "safety", "critical")) {
            return "HIGH";
        }
        if (containsAny(text, "clogged", "slow", "intermittent", "noise", "loose", "leaking", "dim", "malfunction")) {
            return "MEDIUM";
        }
        return "LOW";
    }

    private List<String> buildSuggestedSteps(String category) {
        return switch (category) {
            case "Electrical" -> List.of(
                    "Isolate affected circuit breaker at the floor sub-panel before inspection.",
                    "Inspect wiring terminals, outlets, or transformer casing for thermal damage.",
                    "Verify voltage stability and load balance before restoring power."
            );
            case "Plumbing" -> List.of(
                    "Shut off local isolation valve to prevent further water accumulation.",
                    "Clear trap/drain obstruction or inspect gasket and P-trap seals.",
                    "Pressure-test flow and verify zero seepage before reopening area."
            );
            case "IT & AV" -> List.of(
                    "Verify power, HDMI/DisplayPort cabling, and wall-plate signal continuity.",
                    "Check projector lamp hours / network switch port status in AV rack.",
                    "Test audio-visual output and network latency from podium console."
            );
            case "HVAC" -> List.of(
                    "Inspect thermostat setpoint, damper actuator, and air handler filter.",
                    "Check chilled water / refrigerant line pressure and fan belt tension.",
                    "Confirm room temperature stabilization within ±1.5°C of target."
            );
            default -> List.of(
                    "Inspect structural mounting, fasteners, or hardware integrity on site.",
                    "Secure area with caution signage if physical hazard is present.",
                    "Complete repair and log verification photos before closing ticket."
            );
        };
    }

    private boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) return true;
        }
        return false;
    }
}
