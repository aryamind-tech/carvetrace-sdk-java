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

import com.carvetrace.protocol.ai.proto.BiometricMatchEvent;
import com.carvetrace.protocol.ai.proto.MatchOutcome;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.Pseudonymizer;
import com.google.protobuf.InvalidProtocolBufferException;
import java.util.List;
import java.util.Optional;

/**
 * Decodes {@link BiometricMatchEvent} payloads. Maps the biometric-specific shape into the
 * consensus {@code Actor / Subject / Decision} schema while preserving the AI Act Article 12.2(c) +
 * 12.4-specific evidence (high-risk + real-time-in-public flags surface as part of {@link
 * Decision#reasonCodes()}).
 */
public final class BiometricMatchEventDecoder implements PayloadDecoder {

    private static final java.util.logging.Logger LOG =
            java.util.logging.Logger.getLogger(BiometricMatchEventDecoder.class.getName());

    public static final String EVENT_TYPE = "ai.biometric.match";

    static final String SUBJECT_CATEGORY = "biometric_subject";

    @Override
    public List<DecodedDecisionRecord> decode(
            CarveEvent event, PrivacyMode mode, Pseudonymizer pseudonymizer) {
        BiometricMatchEvent payload;
        try {
            payload = BiometricMatchEvent.parseFrom(event.payload());
        } catch (InvalidProtocolBufferException e) {
            return List.of();
        }
        // Operator patch P1.B — plausibility check : a biometric match with outcome
        // UNSPECIFIED AND no subject pseudonym is garbage (no decision, no who-was-matched).
        // Route to raw fallback.
        if (payload.getOutcome() == MatchOutcome.MATCH_OUTCOME_UNSPECIFIED
                && payload.getInputSubjectPseudonym().isEmpty()) {
            return DecoderSupport.plausibilityFailFallback(
                    event, mode, pseudonymizer, LOG, "biometric_match");
        }

        Actor actor = new Actor("ai_system", payload.getModelId(), payload.getModelVersion());

        Subject subject =
                payload.getInputSubjectPseudonym().isEmpty()
                        ? Subject.UNKNOWN
                        : new Subject(
                                "biometric_subject",
                                pseudonymizer.pseudonymize(
                                        SUBJECT_CATEGORY,
                                        DecoderSupport.hex(
                                                payload.getInputSubjectPseudonym().toByteArray())),
                                payload.getMatchSessionId());

        java.util.List<String> redactedFields = new java.util.ArrayList<>();
        String finalDecision = payload.getFinalDecision();
        if (DecoderSupport.redactFreeText(mode) && !finalDecision.isEmpty()) {
            finalDecision = PrivacyAnnotation.REDACTED_SENTINEL;
            redactedFields.add("decision.selectedOption");
        }

        // Reason codes : flag high-risk + real-time-in-public conditions explicitly so the
        // auditor sees them at a glance. These ARE the AI Act Article 5 prohibited-use signals.
        java.util.List<String> reasons = new java.util.ArrayList<>();
        if (payload.getHighRiskBiometric()) reasons.add("high_risk_biometric");
        if (payload.getRealTimeInPublic()) reasons.add("real_time_in_public");
        if (!payload.getOutcome().equals(MatchOutcome.MATCH_OUTCOME_UNSPECIFIED)) {
            reasons.add("outcome:" + mapOutcome(payload.getOutcome()));
        }
        if (DecoderSupport.redactFreeText(mode) && !reasons.isEmpty()) {
            // Even in public mode we keep the high-risk + real-time-in-public flags, since
            // those are exactly the public-interest signals — but we DO redact the outcome.
            reasons =
                    reasons.stream()
                            .filter(
                                    r ->
                                            r.startsWith("high_risk_biometric")
                                                    || r.startsWith("real_time_in_public"))
                            .toList();
            redactedFields.add("decision.reasonCodes:outcome");
        }
        Decision decision =
                new Decision(
                        EVENT_TYPE,
                        finalDecision,
                        payload.getMatchThresholdUsed(),
                        List.copyOf(reasons),
                        ""); // no free-text rationale on biometric match

        References references =
                new References(
                        DecoderSupport.hex(
                                payload.getReferenceDatabaseSnapshotHash().toByteArray()),
                        DecoderSupport.hex(payload.getModelVersionHash().toByteArray()),
                        payload.getLegalBasis(),
                        DecoderSupport.payloadSha256Hex(event.payload()));

        // Operator patch P1.C — record the public-interest signals that were preserved
        // EVEN IN PUBLIC mode for explicit auditability. AI Act Article 5 prohibited-use
        // flags (high_risk_biometric + real_time_in_public) are the canonical
        // public-interest disclosures ; downstream renderer reads
        // PrivacyAnnotation.publicInterestSignalsPreserved to surface them.
        java.util.List<String> preservedSignals = new java.util.ArrayList<>();
        if (mode == PrivacyMode.PUBLIC) {
            if (payload.getHighRiskBiometric()) preservedSignals.add("high_risk_biometric");
            if (payload.getRealTimeInPublic()) preservedSignals.add("real_time_in_public");
        }
        PrivacyAnnotation annotation =
                DecoderSupport.annotation(mode, redactedFields, pseudonymizer.keyId());
        if (!preservedSignals.isEmpty()) {
            annotation = annotation.withPublicInterestSignalsPreserved(preservedSignals);
        }

        return List.of(
                new DecodedDecisionRecord(
                        DecoderSupport.hex(event.hash().toByteArray()),
                        DecoderSupport.hlcToInstant(event.hlc()),
                        actor,
                        subject,
                        decision,
                        references,
                        Optional.empty(),
                        DecoderSupport.integrity(event),
                        annotation));
    }

    private static String mapOutcome(MatchOutcome outcome) {
        return switch (outcome) {
            case MATCH_OUTCOME_MATCH_FOUND -> "match_found";
            case MATCH_OUTCOME_NO_MATCH -> "no_match";
            case MATCH_OUTCOME_AMBIGUOUS -> "ambiguous";
            case MATCH_OUTCOME_ERROR -> "error";
            case MATCH_OUTCOME_UNSPECIFIED, UNRECOGNIZED -> "";
        };
    }

    @Override
    public String eventTypeLabel() {
        return EVENT_TYPE;
    }

    @Override
    public byte[] schemaHash() {
        return LifecycleSchemaHashes.BIOMETRIC_MATCH;
    }
}
