package com.digitalending.extraction.service;

import com.digitalending.extraction.model.RedactionResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Redacts PII from raw document text before it is sent to any external LLM API.
 *
 * Compliance mandate: No SSNs, account numbers, or income figures tied to an
 * identified individual may leave the trust boundary.
 *
 * Strategy: deterministic regex-based token replacement. Each detected PII value
 * is replaced with a typed placeholder token (e.g., [SSN_0], [PERSON_0]).
 * The service maintains a token→original-value map so the caller can restore
 * sensitive values into the final result without the LLM ever seeing them.
 *
 * Trade-offs vs. NLP-based NER:
 *   + Fully deterministic  -  no ML model drift
 *   + No additional infrastructure dependency
 *   + Audit-friendly: every redaction is logged with its token type
 *   - May miss novel SSN/account formats not covered by regex
 *   - Conservative: may over-redact some legitimate alphanumeric strings
 *   Mitigation: patterns are tested against a corpus of sample pay stubs (see unit tests)
 */
@Slf4j
@Service
public class PiiRedactionService {

    // -----------------------------------------------------------------------
    // PII detection patterns  (ordered: more specific → less specific)
    // -----------------------------------------------------------------------

    /** SSN  -  9-digit format with or without hyphens */
    private static final Pattern SSN = Pattern.compile(
        "\\b(?:SSN|Social Security)?[:\\s]*?(\\d{3}[-\\s]?\\d{2}[-\\s]?\\d{4})\\b",
        Pattern.CASE_INSENSITIVE
    );

    /** Bank / account numbers  -  8 to 17 consecutive digits not part of a date or zip */
    private static final Pattern ACCOUNT_NUMBER = Pattern.compile(
        "(?:Account|Acct|A/C)[.:\\s#]*([\\dX*]{8,17})\\b",
        Pattern.CASE_INSENSITIVE
    );

    /** Routing numbers  -  exactly 9 digits, often prefixed with "Routing" */
    private static final Pattern ROUTING_NUMBER = Pattern.compile(
        "(?:Routing|ABA)[.:\\s#]*(\\d{9})\\b",
        Pattern.CASE_INSENSITIVE
    );

    /** US phone numbers  -  various formats */
    private static final Pattern PHONE = Pattern.compile(
        "\\b(?:\\+?1[-.]?)?(?:\\(\\d{3}\\)|\\d{3})[-.]\\d{3}[-.]\\d{4}\\b"
    );

    /** Email addresses */
    private static final Pattern EMAIL = Pattern.compile(
        "[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}"
    );

    /**
     * Structured "Employee:" or "Name:" label lines  -  the text following the label
     * is the individual's name.  We redact the name value, not the label.
     */
    private static final Pattern LABELED_NAME = Pattern.compile(
        "(?:Employee|Name|EE Name|Payee)[:\\s]+([A-Z][a-z]+(?:\\s[A-Z][a-zA-Z-']+){1,3})",
        Pattern.CASE_INSENSITIVE
    );

    // -----------------------------------------------------------------------

    private record RedactionSpec(Pattern pattern, String tokenPrefix, int captureGroup) {}

    private static final List<RedactionSpec> SPECS = List.of(
        new RedactionSpec(SSN,             "SSN",     1),
        new RedactionSpec(ACCOUNT_NUMBER,  "ACCT",    1),
        new RedactionSpec(ROUTING_NUMBER,  "ROUTING", 1),
        new RedactionSpec(PHONE,           "PHONE",   0),
        new RedactionSpec(EMAIL,           "EMAIL",   0),
        new RedactionSpec(LABELED_NAME,    "PERSON",  1)
    );

    /**
     * Redacts all detected PII from {@code rawText}.
     *
     * @param rawText the document text extracted from a pay stub (e.g., from AWS Textract)
     * @return a RedactionResult containing the scrubbed text and the token→value map
     */
    public RedactionResult redact(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return new RedactionResult("", Collections.emptyMap(), 0);
        }

        String working = rawText;
        Map<String, String> tokenMap = new LinkedHashMap<>();
        Map<String, Integer> counters = new HashMap<>();

        for (RedactionSpec spec : SPECS) {
            StringBuilder sb = new StringBuilder();
            Matcher m = spec.pattern.matcher(working);
            int matchCount = 0;

            while (m.find()) {
                String piiValue = spec.captureGroup == 0 ? m.group() : m.group(spec.captureGroup);
                if (piiValue == null || piiValue.isBlank()) continue;

                // Assign a stable token for each unique PII value within this document
                String token = tokenMap.entrySet().stream()
                    .filter(e -> e.getValue().equals(piiValue))
                    .map(Map.Entry::getKey)
                    .findFirst()
                    .orElseGet(() -> {
                        int idx = counters.merge(spec.tokenPrefix, 0, (old, v) -> old + 1) - 1;
                        String newToken = "[" + spec.tokenPrefix + "_" + idx + "]";
                        tokenMap.put(newToken, piiValue);
                        return newToken;
                    });

                // Replace only the captured group, not the whole match (preserve labels)
                if (spec.captureGroup > 0) {
                    m.appendReplacement(sb, m.group().replace(Matcher.quoteReplacement(piiValue),
                        Matcher.quoteReplacement(token)));
                } else {
                    m.appendReplacement(sb, Matcher.quoteReplacement(token));
                }
                matchCount++;
            }
            m.appendTail(sb);
            working = sb.toString();

            if (matchCount > 0) {
                log.info("[PII-REDACTION] Pattern={} matched {} occurrence(s)  -  tokens assigned",
                    spec.tokenPrefix, matchCount);
            }
        }

        int totalRedactions = tokenMap.size();
        log.info("[PII-REDACTION] Redaction pass complete: {} unique PII tokens replaced", totalRedactions);

        return new RedactionResult(working, Collections.unmodifiableMap(tokenMap), totalRedactions);
    }

    /**
     * Restores a specific token in a string back to its original PII value.
     * Used post-extraction to put the employee name back into the result record,
     * keeping it within the trust boundary.
     */
    public String restoreToken(String text, String token, Map<String, String> tokenMap) {
        String original = tokenMap.get(token);
        if (original == null) return text;
        return text.replace(token, original);
    }
}
