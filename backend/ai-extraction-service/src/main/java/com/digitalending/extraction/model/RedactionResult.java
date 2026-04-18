package com.digitalending.extraction.model;

import java.util.Map;

/**
 * Output of the PII redaction pass.
 *
 * The redactedText is safe to send to any external LLM API.
 * The tokenMap maps each placeholder token back to the original value
 * so the extraction service can restore PII into the final result
 * without the LLM ever seeing it.
 *
 * Example:
 *   original:    "John Smith (SSN: 123-45-6789) works at Acme Corp"
 *   redacted:    "[PERSON_0] (SSN: [SSN_0]) works at [EMPLOYER_0]"
 *   tokenMap:    { "PERSON_0" -> "John Smith", "SSN_0" -> "123-45-6789", "EMPLOYER_0" -> "Acme Corp" }
 */
public record RedactionResult(
    String redactedText,
    Map<String, String> tokenMap,
    int redactionCount
) {}
