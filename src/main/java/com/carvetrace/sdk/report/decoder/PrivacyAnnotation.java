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

import java.util.List;
import java.util.Optional;

/**
 * Honest record of what the decoder did vs. didn't expose, given the {@link PrivacyMode}. Lets a
 * downstream renderer or auditor see exactly which fields were redacted and why.
 *
 * <p>The mode is also recorded inside the report at Phase 2 (proto field on {@code
 * AiEvidenceCoverageReport} / {@code AiDecisionAuditReport}) so this annotation is a per-record
 * refinement of the report-level declaration.
 *
 * @param mode the privacy mode used at decode time.
 * @param redactedFields names of fields that were replaced with the redacted sentinel (e.g. {@code
 *     ["decision.selectedOption", "decision.rationaleSummary", "decision.reasonCodes"]} in {@link
 *     PrivacyMode#PUBLIC}).
 * @param pseudonymizerKeyId identifier of the audience-scoped pseudonymizer key used for subject +
 *     reviewer IDs. {@code "identity"} for {@link PrivacyMode#INTERNAL} (no pseudonymization
 *     applied). Pinned here so an auditor can confirm cross-report unlinkability of pseudonyms
 *     within the same key namespace.
 * @param decodeQuality optional decode-quality signal — populated by the plausibility check in
 *     first-class decoders (operator patch P1.B). When a decode lands in the {@link
 *     RawPayloadFallbackDecoder} because the parsed proto's essential fields are all empty (likely
 *     garbage that proto3 permissively parsed as a default-instance), the annotation carries {@code
 *     "all_essential_fields_empty_likely_garbage"} so the renderer can flag it for the auditor.
 * @param publicInterestSignalsPreserved free-text labels for signals that were preserved EVEN IN
 *     PUBLIC mode because they're public-interest disclosures (e.g. AI Act Article 5 prohibited-use
 *     flags : {@code "high_risk_biometric"}, {@code "real_time_in_public"}). Empty by default ;
 *     populated by decoders that have public-interest fields. Operator decision P1.C : explicit
 *     auditability of the "preserved despite redaction" choice.
 */
public record PrivacyAnnotation(
        PrivacyMode mode,
        List<String> redactedFields,
        String pseudonymizerKeyId,
        Optional<String> decodeQuality,
        List<String> publicInterestSignalsPreserved) {

    /** Sentinel string used in redacted free-text fields. */
    public static final String REDACTED_SENTINEL = "[REDACTED: public mode]";

    /** Decode-quality signal for plausibility-check failures (operator patch P1.B). */
    public static final String DECODE_QUALITY_LIKELY_GARBAGE =
            "all_essential_fields_empty_likely_garbage";

    public PrivacyAnnotation {
        if (mode == null) {
            throw new IllegalArgumentException("mode must not be null");
        }
        redactedFields = redactedFields == null ? List.of() : List.copyOf(redactedFields);
        pseudonymizerKeyId = pseudonymizerKeyId == null ? "" : pseudonymizerKeyId;
        decodeQuality = decodeQuality == null ? Optional.empty() : decodeQuality;
        publicInterestSignalsPreserved =
                publicInterestSignalsPreserved == null
                        ? List.of()
                        : List.copyOf(publicInterestSignalsPreserved);
    }

    /**
     * Backward-compat 3-arg constructor used by every pre-P1.C call site. Defaults {@link
     * #decodeQuality()} to {@link Optional#empty()} and {@link #publicInterestSignalsPreserved()}
     * to an empty list.
     */
    public PrivacyAnnotation(
            PrivacyMode mode, List<String> redactedFields, String pseudonymizerKeyId) {
        this(mode, redactedFields, pseudonymizerKeyId, Optional.empty(), List.of());
    }

    /** Wither for {@link #decodeQuality()} — used by the plausibility-check fallback path. */
    public PrivacyAnnotation withDecodeQuality(String quality) {
        return new PrivacyAnnotation(
                mode,
                redactedFields,
                pseudonymizerKeyId,
                Optional.ofNullable(quality),
                publicInterestSignalsPreserved);
    }

    /**
     * Wither for {@link #publicInterestSignalsPreserved()} — used by decoders that surface
     * public-interest signals (e.g. {@code BiometricMatchEventDecoder} in {@link
     * PrivacyMode#PUBLIC} mode).
     */
    public PrivacyAnnotation withPublicInterestSignalsPreserved(List<String> signals) {
        return new PrivacyAnnotation(
                mode, redactedFields, pseudonymizerKeyId, decodeQuality, signals);
    }
}
