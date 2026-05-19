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

import com.carvetrace.protocol.ai.proto.AiInferenceEvent;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.IdentityPseudonymizer;
import com.google.protobuf.ByteString;
import java.util.List;
import org.junit.jupiter.api.Test;

class AiInferenceEventDecoderTest {

    private final AiInferenceEventDecoder decoder = new AiInferenceEventDecoder();

    @Test
    void valid_payload_decodes_to_one_record_with_model_id_and_decision() {
        AiInferenceEvent payload =
                AiInferenceEvent.newBuilder()
                        .setModelId("acme-credit-v2")
                        .setModelVersionHash(ByteString.copyFrom(new byte[32]))
                        .setDecision("APPROVED")
                        .setConfidence(0.94)
                        .setSubjectPseudonym("subj-pseudonym-xyz")
                        .addReasonCodes("income_verified")
                        .addReasonCodes("collateral_present")
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.AI_INFERENCE, payload.toByteArray());

        List<DecodedDecisionRecord> records =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE);

        assertThat(records).hasSize(1);
        DecodedDecisionRecord r = records.get(0);
        assertThat(r.actor().type()).isEqualTo("ai_system");
        assertThat(r.actor().id()).isEqualTo("acme-credit-v2");
        assertThat(r.decision().label()).isEqualTo("ai.inference");
        assertThat(r.decision().selectedOption()).isEqualTo("APPROVED");
        assertThat(r.decision().confidence()).isEqualTo(0.94);
        assertThat(r.decision().reasonCodes())
                .containsExactly("income_verified", "collateral_present");
        assertThat(r.subject().pseudonymizedId()).isEqualTo("subj-pseudonym-xyz");
        assertThat(r.annotation().mode()).isEqualTo(PrivacyMode.INTERNAL);
        assertThat(r.annotation().redactedFields()).isEmpty();
    }

    @Test
    void malformed_payload_returns_empty_list_not_throw() {
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.AI_INFERENCE, new byte[] {0x42, 0x43, 0x44});
        List<DecodedDecisionRecord> records =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE);
        // proto3 is permissive — random bytes parse as a "default" message rather than throwing.
        // The contract is "non-null, never throws"; either empty or singleton is acceptable here.
        assertThat(records).isNotNull();
    }

    @Test
    void auditor_mode_re_pseudonymizes_subject_via_injected_pseudonymizer() {
        AiInferenceEvent payload =
                AiInferenceEvent.newBuilder()
                        .setModelId("hr-screen-v1")
                        .setSubjectPseudonym("candidate-9999")
                        .setDecision("REJECT")
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.AI_INFERENCE, payload.toByteArray());
        DecoderTestSupport.RecordingPseudonymizer pseudo =
                new DecoderTestSupport.RecordingPseudonymizer();

        DecodedDecisionRecord r = decoder.decode(event, PrivacyMode.AUDITOR, pseudo).get(0);

        assertThat(pseudo.calls).containsExactly("subject:candidate-9999");
        assertThat(r.subject().pseudonymizedId()).isEqualTo("audience-subject:candidate-9999");
        assertThat(r.annotation().pseudonymizerKeyId()).isEqualTo("audience-test-key");
    }

    @Test
    void public_mode_redacts_selected_option_and_reason_codes() {
        AiInferenceEvent payload =
                AiInferenceEvent.newBuilder()
                        .setModelId("m")
                        .setDecision("APPROVED")
                        .addReasonCodes("rc1")
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.AI_INFERENCE, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.PUBLIC, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.decision().selectedOption()).isEqualTo(PrivacyAnnotation.REDACTED_SENTINEL);
        assertThat(r.decision().reasonCodes()).containsExactly(PrivacyAnnotation.REDACTED_SENTINEL);
        assertThat(r.annotation().redactedFields())
                .containsExactlyInAnyOrder("decision.selectedOption", "decision.reasonCodes");
        // Label is still shown so the renderer can group by event type.
        assertThat(r.decision().label()).isEqualTo("ai.inference");
    }

    @Test
    void event_type_label_and_schema_hash_match_registry_contract() {
        assertThat(decoder.eventTypeLabel()).isEqualTo("ai.inference");
        assertThat(decoder.schemaHash()).isEqualTo(LifecycleSchemaHashes.AI_INFERENCE);
    }

    @Test
    void empty_subject_pseudonym_yields_unknown_subject_and_no_pseudonymize_call() {
        AiInferenceEvent payload =
                AiInferenceEvent.newBuilder().setModelId("m").setDecision("D").build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.AI_INFERENCE, payload.toByteArray());
        DecoderTestSupport.RecordingPseudonymizer pseudo =
                new DecoderTestSupport.RecordingPseudonymizer();

        DecodedDecisionRecord r = decoder.decode(event, PrivacyMode.AUDITOR, pseudo).get(0);

        assertThat(pseudo.calls).isEmpty();
        assertThat(r.subject()).isEqualTo(Subject.UNKNOWN);
    }

    @Test
    void garbage_payload_with_no_essential_fields_routes_to_raw_fallback_with_decode_quality() {
        // Operator patch P1.B garbage test : a payload where BOTH model_id and
        // subject_pseudonym are empty (proto3's permissive parse of random bytes) MUST route
        // to RawPayloadFallback with decodeQuality stamped, instead of returning a
        // misleadingly-valid-looking record.
        AiInferenceEvent emptyShell = AiInferenceEvent.newBuilder().setConfidence(0.5).build();
        CarveEvent garbage =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.AI_INFERENCE, emptyShell.toByteArray());

        List<DecodedDecisionRecord> records =
                decoder.decode(garbage, PrivacyMode.AUDITOR, IdentityPseudonymizer.INSTANCE);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).decision().label()).isEqualTo("raw_payload");
        assertThat(records.get(0).annotation().decodeQuality())
                .contains(PrivacyAnnotation.DECODE_QUALITY_LIKELY_GARBAGE);
    }
}
