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

import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.evidence_ai.proto.InferenceEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.IdentityPseudonymizer;
import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;

/** Tests the SLIM Annex-IV InferenceEvent decoder, distinct from AiInferenceEventDecoder. */
class InferenceEventDecoderTest {

    private final InferenceEventDecoder decoder = new InferenceEventDecoder();

    @Test
    void slim_inference_yields_actor_and_decision_with_inference_recorded_label() {
        InferenceEvent payload =
                InferenceEvent.newBuilder()
                        .setModelIdRef("m-1")
                        .setInputHash(ByteString.copyFrom(new byte[32]))
                        .setOutputHash(ByteString.copyFrom(new byte[32]))
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.INFERENCE, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.actor().id()).isEqualTo("m-1");
        assertThat(r.decision().label()).isEqualTo("ai.inference.slim");
        assertThat(r.decision().selectedOption()).isEqualTo("inference_recorded");
        // Slim variant carries no reason codes or rationale.
        assertThat(r.decision().reasonCodes()).isEmpty();
        assertThat(r.decision().rationaleSummary()).isEmpty();
    }

    @Test
    void context_map_subject_pseudonym_is_re_pseudonymized_in_auditor_mode() {
        InferenceEvent payload =
                InferenceEvent.newBuilder()
                        .setModelIdRef("m")
                        .putContext("subject_pseudonym", "subj-abc")
                        .putContext("unrelated_key", "ignored")
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.INFERENCE, payload.toByteArray());
        DecoderTestSupport.RecordingPseudonymizer pseudo =
                new DecoderTestSupport.RecordingPseudonymizer();

        DecodedDecisionRecord r = decoder.decode(event, PrivacyMode.AUDITOR, pseudo).get(0);

        assertThat(pseudo.calls).containsExactly("subject:subj-abc");
        assertThat(r.subject().pseudonymizedId()).isEqualTo("audience-subject:subj-abc");
    }

    @Test
    void no_subject_in_context_yields_unknown_subject() {
        InferenceEvent payload = InferenceEvent.newBuilder().setModelIdRef("m").build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.INFERENCE, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.subject()).isEqualTo(Subject.UNKNOWN);
    }

    @Test
    void references_carry_input_hash_as_model_artifact_proxy() {
        InferenceEvent payload =
                InferenceEvent.newBuilder().setInputHash(ByteString.copyFrom(new byte[32])).build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.INFERENCE, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.references().modelArtifactHash()).hasSize(64);
        // Slim variant has no dataset hash on its proto.
        assertThat(r.references().datasetHash()).isEmpty();
    }

    @Test
    void event_type_label_distinguishes_slim_from_rich() {
        assertThat(decoder.eventTypeLabel()).isEqualTo("ai.inference.slim");
        assertThat(decoder.schemaHash()).isEqualTo(LifecycleSchemaHashes.INFERENCE);
        // Distinct hashes pin Q3 operator decision : two decoders, no fusion.
        assertThat(decoder.schemaHash()).isNotEqualTo(LifecycleSchemaHashes.AI_INFERENCE);
    }

    @Test
    void garbage_payload_without_model_id_ref_or_input_hash_routes_to_raw_fallback() {
        // Operator patch P1.B garbage test : slim inference without model_id_ref AND without
        // input_hash has neither a model nor an input — meaningless. Plausibility routes to
        // RawPayloadFallback with decodeQuality stamped.
        InferenceEvent emptyShell = InferenceEvent.newBuilder().putContext("k", "v").build();
        CarveEvent garbage =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.INFERENCE, emptyShell.toByteArray());

        java.util.List<DecodedDecisionRecord> records =
                decoder.decode(garbage, PrivacyMode.AUDITOR, IdentityPseudonymizer.INSTANCE);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).decision().label()).isEqualTo("raw_payload");
        assertThat(records.get(0).annotation().decodeQuality())
                .contains(PrivacyAnnotation.DECODE_QUALITY_LIKELY_GARBAGE);
    }
}
