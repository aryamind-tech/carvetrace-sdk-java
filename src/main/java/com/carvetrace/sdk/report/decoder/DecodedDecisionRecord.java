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

import java.time.Instant;
import java.util.Optional;

/**
 * Structured per-event audit record matching the consensus format used by AI evidence platforms
 * (TrueScreen, CertifiedData, FireTail). One record per decoded decision ; a {@code
 * CompoundPayload} yields N records (one per sub-event ; see {@link CompoundPayloadDecoder}).
 *
 * <p>This is the Phase 1 Java-record shape exposed by {@link PayloadDecoderService}. Phase 2 adds
 * proto-message counterparts ({@code SampleDecision}) under {@code carvetrace-protocol} for
 * embedding inside {@code AiEvidenceCoverageReport.representative_sample}.
 *
 * @param recordId stable identifier — hex-encoded {@code CarveEvent.hash()} bytes. Lets auditors
 *     cross-reference back to the chain.
 * @param timestamp wall-clock UTC of the event, derived from the HLC physical-time portion (see
 *     {@code HybridLogicalClock.decode}).
 * @param actor who/what made the decision. {@link Actor#UNKNOWN} for fallback decodes.
 * @param subject who/what the decision was about. {@link Subject#UNKNOWN} for fallback.
 * @param decision the decision content. {@link Decision#RAW_PAYLOAD} for fallback.
 * @param references cryptographic references (dataset hash, model hash, policy version, payload
 *     hash).
 * @param oversight present when the source payload is a human-oversight event, OR when the parent
 *     event references a prior oversight by hash.
 * @param integrity per-record chain-link + signature.
 * @param annotation honest record of what was decoded vs. redacted given the privacy mode.
 */
public record DecodedDecisionRecord(
        String recordId,
        Instant timestamp,
        Actor actor,
        Subject subject,
        Decision decision,
        References references,
        Optional<HumanOversight> oversight,
        Integrity integrity,
        PrivacyAnnotation annotation) {

    public DecodedDecisionRecord {
        if (recordId == null) {
            throw new IllegalArgumentException("recordId must not be null");
        }
        if (timestamp == null) {
            throw new IllegalArgumentException("timestamp must not be null");
        }
        if (actor == null) {
            throw new IllegalArgumentException("actor must not be null");
        }
        if (subject == null) {
            throw new IllegalArgumentException("subject must not be null");
        }
        if (decision == null) {
            throw new IllegalArgumentException("decision must not be null");
        }
        if (references == null) {
            throw new IllegalArgumentException("references must not be null");
        }
        if (oversight == null) {
            oversight = Optional.empty();
        }
        if (integrity == null) {
            throw new IllegalArgumentException("integrity must not be null");
        }
        if (annotation == null) {
            throw new IllegalArgumentException("annotation must not be null");
        }
    }

    /**
     * Return a copy of this record with the given annotation. Used by the plausibility-check
     * fallback path (operator patch P1.B) to stamp a {@code decodeQuality} signal onto the
     * raw-fallback record without re-running the full fallback decoder.
     */
    public DecodedDecisionRecord withAnnotation(PrivacyAnnotation newAnnotation) {
        return new DecodedDecisionRecord(
                recordId,
                timestamp,
                actor,
                subject,
                decision,
                references,
                oversight,
                integrity,
                newAnnotation);
    }
}
