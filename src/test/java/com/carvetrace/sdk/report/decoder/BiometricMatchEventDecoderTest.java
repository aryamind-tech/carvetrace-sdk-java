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

import static org.assertj.core.api.Assertions.assertThat;

import com.carvetrace.protocol.ai.proto.BiometricMatchEvent;
import com.carvetrace.protocol.ai.proto.MatchOutcome;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.IdentityPseudonymizer;
import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;

class BiometricMatchEventDecoderTest {

    private final BiometricMatchEventDecoder decoder = new BiometricMatchEventDecoder();

    @Test
    void valid_match_yields_decision_with_outcome_in_reason_codes() {
        BiometricMatchEvent payload =
                BiometricMatchEvent.newBuilder()
                        .setMatchSessionId("sess-abc-123")
                        .setModelId("face-match-v3")
                        .setModelVersion("3.1.0")
                        .setOutcome(MatchOutcome.MATCH_OUTCOME_MATCH_FOUND)
                        .setFinalDecision("MATCH_ACCEPTED")
                        .setMatchThresholdUsed(0.92)
                        .setInputSubjectPseudonym(ByteString.copyFrom(new byte[] {1, 2, 3}))
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.BIOMETRIC_MATCH, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.actor().type()).isEqualTo("ai_system");
        assertThat(r.actor().id()).isEqualTo("face-match-v3");
        assertThat(r.actor().version()).isEqualTo("3.1.0");
        assertThat(r.decision().selectedOption()).isEqualTo("MATCH_ACCEPTED");
        assertThat(r.decision().confidence()).isEqualTo(0.92);
        assertThat(r.decision().reasonCodes()).contains("outcome:match_found");
        assertThat(r.subject().correlationId()).isEqualTo("sess-abc-123");
    }

    @Test
    void high_risk_flags_surface_as_explicit_reason_codes() {
        BiometricMatchEvent payload =
                BiometricMatchEvent.newBuilder()
                        .setHighRiskBiometric(true)
                        .setRealTimeInPublic(true)
                        .setOutcome(MatchOutcome.MATCH_OUTCOME_NO_MATCH)
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.BIOMETRIC_MATCH, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.decision().reasonCodes())
                .containsExactlyInAnyOrder(
                        "high_risk_biometric", "real_time_in_public", "outcome:no_match");
    }

    @Test
    void public_mode_keeps_high_risk_flags_but_redacts_outcome_and_final_decision() {
        // The high-risk + real-time-in-public flags are public-interest signals — they remain
        // visible even under public mode. The outcome and final decision get redacted.
        BiometricMatchEvent payload =
                BiometricMatchEvent.newBuilder()
                        .setHighRiskBiometric(true)
                        .setRealTimeInPublic(true)
                        .setOutcome(MatchOutcome.MATCH_OUTCOME_AMBIGUOUS)
                        .setFinalDecision("REQUIRES_OVERSIGHT")
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.BIOMETRIC_MATCH, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.PUBLIC, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.decision().selectedOption()).isEqualTo(PrivacyAnnotation.REDACTED_SENTINEL);
        assertThat(r.decision().reasonCodes())
                .containsExactlyInAnyOrder("high_risk_biometric", "real_time_in_public");
        assertThat(r.annotation().redactedFields())
                .contains("decision.selectedOption", "decision.reasonCodes:outcome");
    }

    @Test
    void biometric_subject_is_pseudonymized_via_injected_pseudonymizer_in_auditor_mode() {
        BiometricMatchEvent payload =
                BiometricMatchEvent.newBuilder()
                        .setInputSubjectPseudonym(
                                ByteString.copyFrom(
                                        new byte[] {(byte) 0xAA, (byte) 0xBB, (byte) 0xCC}))
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.BIOMETRIC_MATCH, payload.toByteArray());
        DecoderTestSupport.RecordingPseudonymizer pseudo =
                new DecoderTestSupport.RecordingPseudonymizer();

        DecodedDecisionRecord r = decoder.decode(event, PrivacyMode.AUDITOR, pseudo).get(0);

        assertThat(pseudo.calls).containsExactly("biometric_subject:aabbcc");
        assertThat(r.subject().pseudonymizedId()).isEqualTo("audience-biometric_subject:aabbcc");
    }

    @Test
    void references_carry_reference_database_snapshot_and_model_hashes() {
        // Operator patch P1.B plausibility — set outcome + subject so the decoder doesn't
        // route to RawPayloadFallback. Test intent (references population) unaffected.
        BiometricMatchEvent payload =
                BiometricMatchEvent.newBuilder()
                        .setOutcome(MatchOutcome.MATCH_OUTCOME_MATCH_FOUND)
                        .setInputSubjectPseudonym(ByteString.copyFrom(new byte[] {1, 2, 3}))
                        .setReferenceDatabaseSnapshotHash(ByteString.copyFrom(new byte[32]))
                        .setModelVersionHash(ByteString.copyFrom(new byte[32]))
                        .setLegalBasis("Article 7(1)(c) — public security")
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.BIOMETRIC_MATCH, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.references().datasetHash()).hasSize(64); // 32 bytes hex = 64 chars
        assertThat(r.references().modelArtifactHash()).hasSize(64);
        assertThat(r.references().policyVersion()).contains("Article 7");
    }

    @Test
    void event_type_label_and_schema_hash_match_registry_contract() {
        assertThat(decoder.eventTypeLabel()).isEqualTo("ai.biometric.match");
        assertThat(decoder.schemaHash()).isEqualTo(LifecycleSchemaHashes.BIOMETRIC_MATCH);
    }

    @Test
    void garbage_payload_with_unspecified_outcome_and_empty_subject_routes_to_raw_fallback() {
        // Operator patch P1.B garbage test : biometric match with neither outcome nor subject
        // is not a match at all. Plausibility routes to RawPayloadFallback with decodeQuality
        // stamped.
        BiometricMatchEvent emptyShell =
                BiometricMatchEvent.newBuilder().setMatchSessionId("sess-only").build();
        CarveEvent garbage =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.BIOMETRIC_MATCH, emptyShell.toByteArray());

        java.util.List<DecodedDecisionRecord> records =
                decoder.decode(garbage, PrivacyMode.AUDITOR, IdentityPseudonymizer.INSTANCE);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).decision().label()).isEqualTo("raw_payload");
        assertThat(records.get(0).annotation().decodeQuality())
                .contains(PrivacyAnnotation.DECODE_QUALITY_LIKELY_GARBAGE);
    }

    @Test
    void public_mode_preserves_high_risk_and_real_time_flags_in_annotation_signals() {
        // Operator patch P1.C — explicit auditability of the "preserved despite PUBLIC mode"
        // decision. The Article 5 prohibited-use signals (high_risk_biometric +
        // real_time_in_public) remain visible in PUBLIC mode AND get recorded explicitly in
        // PrivacyAnnotation.publicInterestSignalsPreserved so a renderer can surface them as
        // public-interest disclosures rather than hiding them with the redacted fields.
        BiometricMatchEvent payload =
                BiometricMatchEvent.newBuilder()
                        .setHighRiskBiometric(true)
                        .setRealTimeInPublic(true)
                        .setOutcome(MatchOutcome.MATCH_OUTCOME_MATCH_FOUND)
                        .setFinalDecision("MATCH_ACCEPTED")
                        .setInputSubjectPseudonym(ByteString.copyFrom(new byte[] {1, 2, 3}))
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.BIOMETRIC_MATCH, payload.toByteArray());

        DecodedDecisionRecord publik =
                decoder.decode(event, PrivacyMode.PUBLIC, IdentityPseudonymizer.INSTANCE).get(0);
        DecodedDecisionRecord auditor =
                decoder.decode(event, PrivacyMode.AUDITOR, IdentityPseudonymizer.INSTANCE).get(0);

        // PUBLIC mode : both flags present + recorded as preserved-public-interest signals.
        assertThat(publik.annotation().publicInterestSignalsPreserved())
                .containsExactlyInAnyOrder("high_risk_biometric", "real_time_in_public");
        // Final decision still gets redacted as before.
        assertThat(publik.decision().selectedOption())
                .isEqualTo(PrivacyAnnotation.REDACTED_SENTINEL);

        // AUDITOR mode : no "preserved despite redaction" since AUDITOR doesn't redact ;
        // publicInterestSignalsPreserved is empty (signals are visible everywhere by default).
        assertThat(auditor.annotation().publicInterestSignalsPreserved()).isEmpty();
    }
}
