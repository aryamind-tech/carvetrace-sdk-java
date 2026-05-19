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
 * Reviewer attestation when the decision was reviewed by a human. Populated by {@code
 * HumanOversightEventDecoder} ; also by parent decoders that carry a reviewed-by pointer (e.g.
 * {@code BiometricMatchEvent.decision_referenced_oversight}).
 *
 * @param reviewerPseudonym pseudonymized reviewer identifier (audience-scoped per {@link
 *     PrivacyMode}).
 * @param action one of {@code "approve" | "override" | "escalate" | "defer" | "reject"}. Lowercase
 *     string matches the consensus format used by competitive platforms.
 * @param rationale reviewer's free-text rationale. May be redacted in {@link PrivacyMode#PUBLIC}.
 * @param timestampIso ISO-8601 UTC of the review submission.
 */
public record HumanOversight(
        String reviewerPseudonym, String action, String rationale, String timestampIso) {

    public HumanOversight {
        reviewerPseudonym = reviewerPseudonym == null ? "" : reviewerPseudonym;
        action = action == null ? "" : action;
        rationale = rationale == null ? "" : rationale;
        timestampIso = timestampIso == null ? "" : timestampIso;
    }
}
