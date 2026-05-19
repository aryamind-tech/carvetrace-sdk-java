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
import com.carvetrace.protocol.ai.proto.HumanOversightEvent;
import com.carvetrace.protocol.ai.proto.OversightAction;
import com.carvetrace.protocol.compound.proto.CompoundPayload;
import com.carvetrace.protocol.compound.proto.SubEvent;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.sdk.pii.IdentityPseudonymizer;
import com.google.protobuf.ByteString;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class CompoundPayloadDecoderTest {

    private static final byte[] OCP1_MAGIC = "OCP1".getBytes(StandardCharsets.US_ASCII);

    @Test
    void compound_with_three_distinct_sub_events_yields_three_records() {
        AiInferenceEvent inf =
                AiInferenceEvent.newBuilder().setModelId("m").setDecision("APPROVED").build();
        // Operator patch P1.B plausibility — HumanOversight sub-event needs
        // inference_event_hash to avoid routing to RawPayloadFallback. Test intent (compound
        // dispatch to three distinct sub-decoders) unaffected.
        HumanOversightEvent hov =
                HumanOversightEvent.newBuilder()
                        .setInferenceEventHash(ByteString.copyFrom(new byte[32]))
                        .setReviewerId("r")
                        .setAction(OversightAction.APPROVE)
                        .build();
        AiInferenceEvent inf2 =
                AiInferenceEvent.newBuilder().setModelId("m").setDecision("REJECTED").build();

        CompoundPayload compound =
                CompoundPayload.newBuilder()
                        .setMerkleRoot(ByteString.copyFrom(new byte[32]))
                        .addSubEvents(
                                SubEvent.newBuilder()
                                        .setEventType("ai.inference")
                                        .setPayload(ByteString.copyFrom(inf.toByteArray()))
                                        .setSubHash(ByteString.copyFrom(new byte[32]))
                                        .build())
                        .addSubEvents(
                                SubEvent.newBuilder()
                                        .setEventType("ai.human_oversight")
                                        .setPayload(ByteString.copyFrom(hov.toByteArray()))
                                        .setSubHash(ByteString.copyFrom(new byte[32]))
                                        .build())
                        .addSubEvents(
                                SubEvent.newBuilder()
                                        .setEventType("ai.inference")
                                        .setPayload(ByteString.copyFrom(inf2.toByteArray()))
                                        .setSubHash(ByteString.copyFrom(new byte[32]))
                                        .build())
                        .build();
        byte[] payload = prefixMagic(compound.toByteArray());
        CarveEvent event = DecoderTestSupport.eventWithPayload(new byte[32], payload);

        PayloadDecoderRegistry registry = PayloadDecoderRegistry.withDefaults();
        CompoundPayloadDecoder decoder = new CompoundPayloadDecoder(registry);

        java.util.List<DecodedDecisionRecord> records =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE);

        assertThat(records).hasSize(3);
        assertThat(records.get(0).decision().label()).isEqualTo("ai.inference");
        assertThat(records.get(0).decision().selectedOption()).isEqualTo("APPROVED");
        assertThat(records.get(1).decision().label()).isEqualTo("ai.human_oversight");
        assertThat(records.get(1).oversight()).isPresent();
        assertThat(records.get(2).decision().selectedOption()).isEqualTo("REJECTED");
    }

    @Test
    void unknown_sub_event_type_falls_back_to_raw_payload_decoder() {
        SubEvent sub =
                SubEvent.newBuilder()
                        .setEventType("vendor.specific.something")
                        .setPayload(ByteString.copyFrom("opaque".getBytes()))
                        .setSubHash(ByteString.copyFrom(new byte[32]))
                        .build();
        CompoundPayload compound = CompoundPayload.newBuilder().addSubEvents(sub).build();
        byte[] payload = prefixMagic(compound.toByteArray());
        CarveEvent event = DecoderTestSupport.eventWithPayload(new byte[32], payload);

        PayloadDecoderRegistry registry = PayloadDecoderRegistry.withDefaults();
        CompoundPayloadDecoder decoder = new CompoundPayloadDecoder(registry);

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.decision().label()).isEqualTo("raw_payload");
        assertThat(r.decision().selectedOption()).startsWith("undecoded_schema_hash=");
    }

    @Test
    void nested_compound_is_detected_and_decoded_as_raw_payload_with_warning_logged() {
        // Build a nested compound : outer compound has one sub-event whose event_type is also
        // "compound" (the inner sub-event payload is itself an OCP1+CompoundPayload blob).
        SubEvent nested =
                SubEvent.newBuilder()
                        .setEventType("compound")
                        .setPayload(
                                ByteString.copyFrom(
                                        prefixMagic(
                                                CompoundPayload.newBuilder()
                                                        .build()
                                                        .toByteArray())))
                        .setSubHash(ByteString.copyFrom(new byte[32]))
                        .build();
        CompoundPayload outer = CompoundPayload.newBuilder().addSubEvents(nested).build();
        byte[] payload = prefixMagic(outer.toByteArray());
        CarveEvent event = DecoderTestSupport.eventWithPayload(new byte[32], payload);

        PayloadDecoderRegistry registry = PayloadDecoderRegistry.withDefaults();
        CompoundPayloadDecoder decoder = new CompoundPayloadDecoder(registry);

        java.util.List<DecodedDecisionRecord> records =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE);

        // Depth cap = 1 → nested compound decoded as raw payload (NOT recursed into).
        assertThat(records).hasSize(1);
        assertThat(records.get(0).decision().label()).isEqualTo("raw_payload");
    }

    @Test
    void payload_without_OCP1_magic_falls_through_to_raw_payload_fallback() {
        // Some envelope bytes that don't start with "OCP1" — the compound decoder should not
        // attempt to parse them as a CompoundPayload.
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        new byte[32], new byte[] {0x01, 0x02, 0x03, 0x04, 0x05});

        PayloadDecoderRegistry registry = PayloadDecoderRegistry.withDefaults();
        CompoundPayloadDecoder decoder = new CompoundPayloadDecoder(registry);

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.decision().label()).isEqualTo("raw_payload");
    }

    @Test
    void empty_sub_events_list_yields_empty_records_list() {
        CompoundPayload compound = CompoundPayload.newBuilder().build();
        byte[] payload = prefixMagic(compound.toByteArray());
        CarveEvent event = DecoderTestSupport.eventWithPayload(new byte[32], payload);

        PayloadDecoderRegistry registry = PayloadDecoderRegistry.withDefaults();
        CompoundPayloadDecoder decoder = new CompoundPayloadDecoder(registry);

        java.util.List<DecodedDecisionRecord> records =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE);

        assertThat(records).isEmpty();
    }

    private static byte[] prefixMagic(byte[] proto) {
        byte[] out = new byte[OCP1_MAGIC.length + proto.length];
        System.arraycopy(OCP1_MAGIC, 0, out, 0, OCP1_MAGIC.length);
        System.arraycopy(proto, 0, out, OCP1_MAGIC.length, proto.length);
        return out;
    }
}
