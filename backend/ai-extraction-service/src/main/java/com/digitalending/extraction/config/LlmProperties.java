package com.digitalending.extraction.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "llm")
public record LlmProperties(
    String provider,
    String apiKey,
    String model,
    String baseUrl,
    int timeoutSeconds,
    int maxRetries,
    double temperature
) {}
