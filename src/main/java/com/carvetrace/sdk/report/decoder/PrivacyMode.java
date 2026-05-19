/*
 * Copyright (c) 2026 Aryamind SARL
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 */
package com.carvetrace.sdk.report.decoder;

/**
 * Privacy mode at report generation time. Controls how aggressively the decoder layer pseudonymizes
 * identifiers and redacts free-text fields.
 *
 * <p>The mode is declared at CLI invocation (Phase 5 : {@code --privacy-mode <mode>}) and recorded
 * inside the generated report (Phase 2 : {@code privacy_mode} proto field on {@code
 * AiEvidenceCoverageReport} / {@code AiDecisionAuditReport}) so the auditor / regulator can see
 * what was decoded vs. redacted.
 *
 * <p>The {@code Pseudonymizer} injected into decoders is always <b>audience-scoped</b> (per
 * operator decision Q1 of the pre-Phase-1 RECON) : it re-pseudonymizes already-pseudonymized
 * subject IDs with a per-report-audience HMAC key, so the producer's HMAC key never leaves the
 * customer. For {@link #INTERNAL} mode, pass an {@link IdentityPseudonymizer} (pass-through ; no
 * secret needed).
 */
public enum PrivacyMode {

    /**
     * Customer staff only. All payload fields decoded ; subject pseudonyms passed through unchanged
     * (caller must inject {@link IdentityPseudonymizer}). The customer's internal lookup table
     * (held customer-side) can map the on-chain pseudonym back to the underlying identity if
     * needed.
     */
    INTERNAL,

    /**
     * External auditor under NDA. All payload fields decoded ; subject pseudonyms
     * <b>re-pseudonymized</b> with an audience-scoped HMAC key so the auditor cannot cross-link
     * pseudonyms with other reports of the same customer (cross-report unlinkability). Sensitive
     * free-text fields kept verbatim.
     */
    AUDITOR,

    /**
     * Authority inspection. Same re-pseudonymization as {@link #AUDITOR} (or a scope-specific one
     * provided by the authority). All payload fields decoded ; the authority is expected to have a
     * legal basis for re-identification when needed.
     */
    REGULATOR,

    /**
     * Demo / training / external sharing. Subject pseudonyms re-pseudonymized AND free-text fields
     * (rationale, decision detail, reason codes) replaced with a {@code "[REDACTED: public mode]"}
     * sentinel. Useful for sharing the report shape without exposing business- sensitive content.
     */
    PUBLIC
}
