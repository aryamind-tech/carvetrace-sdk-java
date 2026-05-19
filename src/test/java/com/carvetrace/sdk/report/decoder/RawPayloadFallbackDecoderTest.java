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
import com.carvetrace.sdk.pii.IdentityPseudonymizer;
import org.junit.jupiter.api.Test;

class RawPayloadFallbackDecoderTest {

    private final RawPayloadFallbackDecoder decoder = RawPayloadFallbackDecoder.INSTANCE;

    @Test
    void unknown_payload_yields_record_with_raw_payload_label_and_payload_hash() {
        byte[] schemaHash = new byte[32];
        java.util.Arrays.fill(schemaHash, (byte) 0xCA);
        byte[] payload = "opaque vendor-specific bytes".getBytes();
        CarveEvent event = DecoderTestSupport.eventWithPayload(schemaHash, payload);

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.actor()).isEqualTo(Actor.UNKNOWN);
        assertThat(r.subject()).isEqualTo(Subject.UNKNOWN);
        assertThat(r.decision().label()).isEqualTo("raw_payload");
        assertThat(r.decision().selectedOption()).startsWith("undecoded_schema_hash=");
        assertThat(r.decision().selectedOption()).contains("cacacaca");
        assertThat(r.references().payloadHash()).hasSize(64); // SHA-256 hex
    }

    @Test
    void empty_payload_still_produces_well_formed_record() {
        CarveEvent event = DecoderTestSupport.eventWithPayload(new byte[32], new byte[0]);
        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.AUDITOR, IdentityPseudonymizer.INSTANCE).get(0);
        assertThat(r.references().payloadHash()).hasSize(64); // SHA-256 of empty is still 32 bytes
        assertThat(r.decision().label()).isEqualTo("raw_payload");
    }

    @Test
    void privacy_mode_recorded_on_annotation() {
        for (PrivacyMode mode : PrivacyMode.values()) {
            CarveEvent event = DecoderTestSupport.eventWithPayload(new byte[32], new byte[] {1});
            DecodedDecisionRecord r =
                    decoder.decode(event, mode, IdentityPseudonymizer.INSTANCE).get(0);
            assertThat(r.annotation().mode()).isEqualTo(mode);
        }
    }

    @Test
    void schema_hash_returns_null_indicating_fallback_dispatch() {
        // The fallback is keyed by absence-of-match in the registry, not by a schema_hash hit.
        assertThat(decoder.schemaHash()).isNull();
        assertThat(decoder.eventTypeLabel()).isEqualTo("raw_payload");
    }
}
