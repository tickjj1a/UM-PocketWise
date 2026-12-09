package service;

import exception.AIServiceException;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Integrated from teammate's RecBill&SubscripUsage module.
 * Connects to ILMU AI (https://api.ilmu.ai/v1/chat/completions) to answer questions
 * about recurring billing, subscriptions, and usage in simple language.
 */
public class AIHelper {
    private final String apiKey;

    public AIHelper(String apiKey) {
        this.apiKey = apiKey;
    }

    public String askWithFallback(String prompt, String localSummary) {
        try {
            return ask(prompt);
        } catch (AIServiceException e) {
            if (localSummary != null && !localSummary.isEmpty()) {
                return "Offline billing summary (AI service unreachable right now):\n" + localSummary;
            }
            return "Sorry, the billing assistant is unavailable right now. Please try again later.";
        }
    }

    public String ask(String prompt) throws AIServiceException {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new AIServiceException("AI API key is not configured.");
        }
        try {
            URL url = URI.create("https://api.ilmu.ai/v1/chat/completions").toURL();
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();

            connection.setRequestMethod("POST");
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(12000);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("Authorization", "Bearer " + apiKey);
            connection.setDoOutput(true);

            String systemPrompt = "You are a helpful subscription billing assistant. Explain billing and usage in simple language. Reply in plain text only. Do not use markdown, asterisks, or hashtags. Keep answers short.";
            String systemMessage = "{\"role\": \"system\", \"content\": \"" + systemPrompt + "\"}";
            String safePrompt = prompt.replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n")
                    .replace("\r", "\\r")
                    .replace("\t", "\\t");

            String userMessage = "{\"role\": \"user\", \"content\": \"" + safePrompt + "\"}";

            String json = "{"
                    + "\"model\": \"ilmu-v3.1\","
                    + "\"messages\": [" + systemMessage + ", " + userMessage + "]"
                    + "}";

            try (OutputStream output = connection.getOutputStream()) {
                output.write(json.getBytes(StandardCharsets.UTF_8));
            }

            int status = connection.getResponseCode();
            InputStream input = (status >= 200 && status < 300)
                    ? connection.getInputStream()
                    : connection.getErrorStream();

            StringBuilder response = new StringBuilder();
            if (input != null) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(input, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                }
            }
            connection.disconnect();

            if (status < 200 || status >= 300) {
                throw new AIServiceException("AI API Error (" + status + "): " + response.toString());
            }

            String result = response.toString();
            int start = result.indexOf("\"content\":\"");
            if (start == -1) {
                throw new AIServiceException("Unable to read AI response.");
            }
            start = start + 11;
            int end = start;

            while (end < result.length()) {
                char c = result.charAt(end);
                if (c == '\\') {
                    end += 2;
                    continue;
                }
                if (c == '"') {
                    break;
                }
                end++;
            }

            if (end >= result.length()) {
                throw new AIServiceException("Invalid AI response.");
            }

            String answer = result.substring(start, end);
            return answer.replace("\\n", "\n")
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
        } catch (AIServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new AIServiceException("AI connection failed: " + e.getMessage());
        }
    }
}
