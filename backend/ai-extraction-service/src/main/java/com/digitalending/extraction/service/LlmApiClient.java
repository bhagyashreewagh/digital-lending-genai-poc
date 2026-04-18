package com.digitalending.extraction.service;

import com.digitalending.extraction.model.ExtractedPayStubData;

/**
 * Contract for calling a Large Language Model API.
 *
 * The interface is kept narrow and synchronous from the caller's perspective  - 
 * async behaviour lives in PayStubExtractionService via @Async.
 *
 * Implementations:
 *   MockLlmApiClient    -  deterministic stub; active on spring profile "mock"
 *   OpenAiLlmApiClient  -  calls GPT-4o via the OpenAI Chat Completions API
 *
 * IMPORTANT: The redactedText passed to extract() must have already passed through
 * PiiRedactionService. This interface does NOT enforce that  -  it is the caller's
 * responsibility. Any implementation that calls an external API must document the
 * data classification of text it transmits.
 */
public interface LlmApiClient {

    /**
     * @param redactedText   PII-scrubbed pay stub text safe to transmit externally
     * @param applicationId  Used for tracing / log correlation; never sent to the LLM
     * @return structured extraction result; never null  -  throws ExtractionException on failure
     */
    ExtractedPayStubData extract(String redactedText, String applicationId);
}
