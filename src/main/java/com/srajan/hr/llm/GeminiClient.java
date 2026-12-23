package com.srajan.hr.llm;

import com.fasterxml.jackson.databind.JsonNode;

/** Sends one generateContent request. Tests replace it with a scripted version. */
@FunctionalInterface
public interface GeminiClient {
    JsonNode generate(JsonNode request) throws Exception;
}
