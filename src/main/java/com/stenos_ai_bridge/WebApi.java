package com.stenos_ai_bridge;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.stenos_ai_bridge.local.SmolChat;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

public class WebApi {
    private static final Gson GSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    public static String ask(BridgeConfig cfg, BridgeConfig.Provider provider, String systemPrompt,
                             List<SmolChat.Turn> history, String userPrompt) throws IOException, InterruptedException {
        return switch (provider) {
            case GEMINI -> askGemini(cfg.geminiKey, cfg.geminiModel, systemPrompt, history, userPrompt);
            case CLAUDE -> askClaude(cfg.claudeKey, cfg.claudeModel, systemPrompt, history, userPrompt);
            case OPENAI -> askOpenAi("https://api.openai.com/v1/chat/completions", cfg.openaiKey, cfg.openaiModel, systemPrompt, history, userPrompt, false);
            case GROQ -> askOpenAi("https://api.groq.com/openai/v1/chat/completions", cfg.groqKey, cfg.groqModel, systemPrompt, history, userPrompt, false);
            case OPENROUTER -> askOpenAi("https://openrouter.ai/api/v1/chat/completions", cfg.openrouterKey, cfg.openrouterModel, systemPrompt, history, userPrompt, true);
            case XAI -> askOpenAi("https://api.x.ai/v1/chat/completions", cfg.xaiKey, cfg.xaiModel, systemPrompt, history, userPrompt, false);
            case OLLAMA -> askOpenAi(cfg.ollamaUrl, "", cfg.ollamaModel, systemPrompt, history, userPrompt, false);
            case CUSTOM -> askOpenAi(cfg.customUrl, cfg.customKey, cfg.customModel, systemPrompt, history, userPrompt, false);
            default -> throw new IllegalArgumentException("Not a cloud provider: " + provider);
        };
    }

    private static String askGemini(String apiKey, String model, String systemPrompt,
                                    List<SmolChat.Turn> history, String userPrompt) throws IOException, InterruptedException {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IOException("No Gemini API key set");
        }
        String encodedModel = URLEncoder.encode(model, StandardCharsets.UTF_8);
        String url = "https://generativelanguage.googleapis.com/v1beta/models/" + encodedModel + ":generateContent";

        JsonObject body = new JsonObject();
        if (!systemPrompt.isBlank()) {
            JsonObject sys = new JsonObject();
            JsonArray parts = new JsonArray();
            JsonObject part = new JsonObject();
            part.addProperty("text", systemPrompt);
            parts.add(part);
            sys.add("parts", parts);
            body.add("system_instruction", sys);
        }

        JsonArray contents = new JsonArray();
        for (SmolChat.Turn turn : history) {
            contents.add(geminiTurn("user", turn.prompt()));
            contents.add(geminiTurn("model", turn.reply()));
        }
        contents.add(geminiTurn("user", userPrompt));
        body.add("contents", contents);

        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey.trim())
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException(formatHttpError(resp.statusCode(), resp.body()));
        }

        JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
        JsonArray candidates = json.getAsJsonArray("candidates");
        if (candidates == null || candidates.isEmpty()) {
            throw new IOException("Empty response from Gemini");
        }
        JsonObject content = candidates.get(0).getAsJsonObject().getAsJsonObject("content");
        if (content == null) throw new IOException("Blocked or empty Gemini reply");
        JsonArray parts = content.getAsJsonArray("parts");
        if (parts == null || parts.isEmpty()) throw new IOException("Empty Gemini reply");

        StringBuilder out = new StringBuilder();
        for (JsonElement el : parts) {
            JsonObject p = el.getAsJsonObject();
            if (p.has("text")) out.append(p.get("text").getAsString());
        }
        return out.toString().trim();
    }

    private static JsonObject geminiTurn(String role, String text) {
        JsonObject turn = new JsonObject();
        turn.addProperty("role", role);
        JsonArray parts = new JsonArray();
        JsonObject part = new JsonObject();
        part.addProperty("text", text);
        parts.add(part);
        turn.add("parts", parts);
        return turn;
    }

    private static String askClaude(String apiKey, String model, String systemPrompt,
                                    List<SmolChat.Turn> history, String userPrompt) throws IOException, InterruptedException {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IOException("No Claude API key set");
        }

        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("max_tokens", 300);
        if (!systemPrompt.isBlank()) {
            body.addProperty("system", systemPrompt);
        }

        JsonArray messages = new JsonArray();
        for (SmolChat.Turn turn : history) {
            messages.add(roleMsg("user", turn.prompt()));
            messages.add(roleMsg("assistant", turn.reply()));
        }
        messages.add(roleMsg("user", userPrompt));
        body.add("messages", messages);

        HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.anthropic.com/v1/messages"))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("x-api-key", apiKey.trim())
                .header("anthropic-version", "2023-06-01")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException(formatHttpError(resp.statusCode(), resp.body()));
        }

        JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
        JsonArray content = json.getAsJsonArray("content");
        if (content == null || content.isEmpty()) {
            throw new IOException("Empty response from Claude");
        }

        StringBuilder out = new StringBuilder();
        for (JsonElement el : content) {
            JsonObject block = el.getAsJsonObject();
            if ("text".equals(block.has("type") ? block.get("type").getAsString() : "") && block.has("text")) {
                out.append(block.get("text").getAsString());
            }
        }
        return out.toString().trim();
    }

    private static String askOpenAi(String url, String apiKey, String model, String systemPrompt,
                                    List<SmolChat.Turn> history, String userPrompt, boolean openRouter)
            throws IOException, InterruptedException {
        boolean needsKey = !url.contains("localhost") && !url.contains("127.0.0.1");
        if (needsKey && (apiKey == null || apiKey.isBlank())) {
            throw new IOException("No API key set");
        }

        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("max_tokens", 300);

        JsonArray messages = new JsonArray();
        if (!systemPrompt.isBlank()) {
            messages.add(roleMsg("system", systemPrompt));
        }
        for (SmolChat.Turn turn : history) {
            messages.add(roleMsg("user", turn.prompt()));
            messages.add(roleMsg("assistant", turn.reply()));
        }
        messages.add(roleMsg("user", userPrompt));
        body.add("messages", messages);

        // let people paste base url or full path
        String endpoint = normalizeChatUrl(url);
        URI uri;
        try {
            uri = URI.create(endpoint);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid endpoint URL: " + endpoint);
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8));

        if (apiKey != null && !apiKey.isBlank()) {
            builder.header("Authorization", "Bearer " + apiKey.trim());
        }
        if (openRouter) {
            builder.header("HTTP-Referer", "https://modrinth.com/mod/ai-bridge");
            builder.header("X-Title", "Steno's AI Bridge");
        }

        HttpResponse<String> resp = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException(formatHttpError(resp.statusCode(), resp.body()));
        }

        JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
        JsonArray choices = json.getAsJsonArray("choices");
        if (choices == null || choices.isEmpty()) {
            throw new IOException("Empty response");
        }
        JsonObject msg = choices.get(0).getAsJsonObject().getAsJsonObject("message");
        if (msg == null || !msg.has("content") || msg.get("content").isJsonNull()) {
            throw new IOException("Empty reply");
        }
        return msg.get("content").getAsString().trim();
    }

    private static JsonObject roleMsg(String role, String content) {
        JsonObject obj = new JsonObject();
        obj.addProperty("role", role);
        obj.addProperty("content", content);
        return obj;
    }

    private static String formatHttpError(int status, String body) {
        String detail = "";
        try {
            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            if (json.has("error")) {
                JsonElement err = json.get("error");
                if (err.isJsonObject() && err.getAsJsonObject().has("message")) {
                    detail = err.getAsJsonObject().get("message").getAsString();
                } else if (err.isJsonPrimitive()) {
                    detail = err.getAsString();
                }
            }
        } catch (JsonParseException | IllegalStateException ignored) {
        }

        if (detail.length() > 110) {detail = detail.substring(0, 110) + "...";}
        if (!detail.isBlank()) {return "HTTP " + status + ": " + detail;}

        return switch (status) {
            case 401 -> "HTTP 401: Invalid API key";
            case 403 -> "HTTP 403: Access denied";
            case 404 -> "HTTP 404: Model or endpoint not found";
            case 429 -> "HTTP 429: Rate limited";
            default -> "HTTP " + status;
        };
    }

    private static String normalizeChatUrl(String raw) {
        String s = raw == null ? "" : raw.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        if (s.endsWith("/chat/completions")) return s;
        if (s.endsWith("/v1")) return s + "/chat/completions";
        return s + "/v1/chat/completions";
    }
}
