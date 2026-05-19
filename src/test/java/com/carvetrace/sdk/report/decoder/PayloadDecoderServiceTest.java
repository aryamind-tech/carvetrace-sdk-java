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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.carvetrace.protocol.ai.proto.AiInferenceEvent;
import com.carvetrace.protocol.compound.proto.CompoundPayload;
import com.carvetrace.protocol.compound.proto.SubEvent;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.IdentityPseudonymizer;
import com.google.protobuf.ByteString;
import java.util.List;
import org.junit.jupiter.api.Test;

class PayloadDecoderServiceTest {

    private final PayloadDecoderService service = PayloadDecoderService.withDefaults();

    @Test
    void withDefaults_constructs_service_backed_by_default_registry() {
        assertThat(service.registry().firstClassCount()).isEqualTo(5);
    }

    @Test
    void decode_dispatches_first_class_decoder_off_schema_hash() {
        AiInferenceEvent payload = AiInferenceEvent.newBuilder().setModelId("m").build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.AI_INFERENCE, payload.toByteArray());

        List<DecodedDecisionRecord> records =
                service.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).decision().label()).isEqualTo("ai.inference");
    }

    @Test
    void decode_dispatches_compound_decoder_when_OCP1_magic_present_regardless_of_schema_hash() {
        // Operator patch P1.B plausibility — AiInferenceEvent sub-event needs model_id (or
        // subject_pseudonym) to avoid routing to RawPayloadFallback. Test intent (OCP1
        // dispatch short-circuit beats schema_hash dispatch) unaffected.
        AiInferenceEvent inf =
                AiInferenceEvent.newBuilder()
                        .setModelId("fixture-model-v1")
                        .setDecision("X")
                        .build();
        CompoundPayload c =
                CompoundPayload.newBuilder()
                        .addSubEvents(
                                SubEvent.newBuilder()
                                        .setEventType("ai.inference")
                                        .setPayload(ByteString.copyFrom(inf.toByteArray()))
                                        .build())
                        .build();
        byte[] payload = new byte[4 + c.toByteArray().length];
        System.arraycopy("OCP1".getBytes(), 0, payload, 0, 4);
        System.arraycopy(c.toByteArray(), 0, payload, 4, c.toByteArray().length);
        // Use an unknown schema_hash to prove dispatch goes via OCP1 magic, not schema_hash.
        CarveEvent event = DecoderTestSupport.eventWithPayload(new byte[32], payload);

        List<DecodedDecisionRecord> records =
                service.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).decision().label()).isEqualTo("ai.inference");
    }

    @Test
    void unknown_schema_hash_falls_through_to_raw_payload_decoder() {
        byte[] unknownSchema = new byte[32];
        java.util.Arrays.fill(unknownSchema, (byte) 0xDD);
        CarveEvent event = DecoderTestSupport.eventWithPayload(unknownSchema, new byte[] {0x01});

        List<DecodedDecisionRecord> records =
                service.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).decision().label()).isEqualTo("raw_payload");
    }

    @Test
    void all_arguments_required_non_null() {
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.AI_INFERENCE, new byte[] {});
        assertThatThrownBy(
                        () ->
                                service.decode(
                                        null, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> service.decode(event, null, IdentityPseudonymizer.INSTANCE))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> service.decode(event, PrivacyMode.INTERNAL, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void different_privacy_modes_produce_different_decoded_output() {
        AiInferenceEvent payload =
                AiInferenceEvent.newBuilder()
                        .setModelId("m")
                        .setDecision("APPROVED")
                        .addReasonCodes("rc1")
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.AI_INFERENCE, payload.toByteArray());

        DecodedDecisionRecord internal =
                service.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);
        DecodedDecisionRecord publik =
                service.decode(event, PrivacyMode.PUBLIC, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(internal.decision().selectedOption()).isEqualTo("APPROVED");
        assertThat(publik.decision().selectedOption())
                .isEqualTo(PrivacyAnnotation.REDACTED_SENTINEL);
        assertThat(internal.annotation().mode()).isEqualTo(PrivacyMode.INTERNAL);
        assertThat(publik.annotation().mode()).isEqualTo(PrivacyMode.PUBLIC);
    }
}
