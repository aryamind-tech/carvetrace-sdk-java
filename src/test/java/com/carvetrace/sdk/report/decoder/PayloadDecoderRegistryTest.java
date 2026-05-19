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

import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import org.junit.jupiter.api.Test;

class PayloadDecoderRegistryTest {

    @Test
    void withDefaults_registers_exactly_the_five_first_class_decoders() {
        PayloadDecoderRegistry r = PayloadDecoderRegistry.withDefaults();
        assertThat(r.firstClassCount()).isEqualTo(5);
    }

    @Test
    void each_first_class_schema_hash_dispatches_to_its_decoder() {
        PayloadDecoderRegistry r = PayloadDecoderRegistry.withDefaults();
        assertThat(r.forSchemaHash(LifecycleSchemaHashes.AI_INFERENCE))
                .isInstanceOf(AiInferenceEventDecoder.class);
        assertThat(r.forSchemaHash(LifecycleSchemaHashes.HUMAN_OVERSIGHT))
                .isInstanceOf(HumanOversightEventDecoder.class);
        assertThat(r.forSchemaHash(LifecycleSchemaHashes.BIOMETRIC_MATCH))
                .isInstanceOf(BiometricMatchEventDecoder.class);
        assertThat(r.forSchemaHash(LifecycleSchemaHashes.MODEL_REGISTRATION))
                .isInstanceOf(ModelRegistrationEventDecoder.class);
        assertThat(r.forSchemaHash(LifecycleSchemaHashes.INFERENCE))
                .isInstanceOf(InferenceEventDecoder.class);
    }

    @Test
    void unknown_schema_hash_returns_fallback() {
        PayloadDecoderRegistry r = PayloadDecoderRegistry.withDefaults();
        byte[] unknown = new byte[32];
        java.util.Arrays.fill(unknown, (byte) 0xEE);
        assertThat(r.forSchemaHash(unknown)).isInstanceOf(RawPayloadFallbackDecoder.class);
        assertThat(r.forSchemaHash(null)).isInstanceOf(RawPayloadFallbackDecoder.class);
    }

    @Test
    void event_type_dispatch_finds_first_class_decoders_for_compound_sub_events() {
        PayloadDecoderRegistry r = PayloadDecoderRegistry.withDefaults();
        assertThat(r.forEventType("ai.inference"))
                .containsInstanceOf(AiInferenceEventDecoder.class);
        assertThat(r.forEventType("ai.human_oversight"))
                .containsInstanceOf(HumanOversightEventDecoder.class);
        assertThat(r.forEventType("compound")).containsInstanceOf(CompoundPayloadDecoder.class);
        assertThat(r.forEventType("nonexistent.event.type")).isEmpty();
    }

    @Test
    void setFallback_replaces_default_fallback() {
        PayloadDecoderRegistry r = PayloadDecoderRegistry.withDefaults();
        AiInferenceEventDecoder custom = new AiInferenceEventDecoder();
        r.setFallback(custom);
        // Unknown schema_hash now dispatches to the custom decoder.
        assertThat(r.forSchemaHash(new byte[32])).isSameAs(custom);
    }
}
