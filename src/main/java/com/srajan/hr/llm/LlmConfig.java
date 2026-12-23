package com.srajan.hr.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnExpression("!'${hr.gemini.api-key:}'.isBlank()")
public class LlmConfig {
    @Bean
    LlmAgent llmAgent(ObjectMapper json, @Value("${hr.gemini.api-key}") String key, @Value("${hr.gemini.model}") String model) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        URI uri = URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent");
        return new LlmAgent(json, request -> {
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json").header("x-goog-api-key", key)
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(request))).build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IllegalStateException("Gemini returned " + response.statusCode());
            return json.readTree(response.body());
        });
    }
}
