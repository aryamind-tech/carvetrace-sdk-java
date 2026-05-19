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

import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.event.EventHash;
import com.carvetrace.protocol.time.HybridLogicalClock;
import com.carvetrace.sdk.pii.Pseudonymizer;
import java.util.List;
import java.util.Optional;

/**
 * Shared scaffolding for decoder tests : CarveEvent builders that wrap raw payload bytes with
 * deterministic envelope metadata, plus a {@link Pseudonymizer} stub that records its calls so
 * tests can assert subject IDs were re-pseudonymized through the audience-scoped seam.
 */
final class DecoderTestSupport {

    static final EventHash GENESIS = EventHash.GENESIS;

    static final byte[] DUMMY_FINGERPRINT = filled(32, (byte) 0x42);

    static final byte[] DUMMY_SIGNATURE = filled(64, (byte) 0x7F);

    static final long FIXED_HLC = HybridLogicalClock.encode(1_700_000_000_000L, 0);

    private DecoderTestSupport() {}

    /** Build a CarveEvent whose payload is the given bytes ; schema_hash drives dispatch. */
    static CarveEvent eventWithPayload(byte[] schemaHash, byte[] payload) {
        return new CarveEvent(
                hashFor(payload),
                GENESIS,
                FIXED_HLC,
                schemaHash,
                DUMMY_FINGERPRINT,
                payload,
                DUMMY_SIGNATURE,
                List.of());
    }

    /** Build a CarveEvent with all envelope fields explicit ; useful for chain-link tests. */
    static CarveEvent eventWithMetadata(
            byte[] schemaHash, byte[] payload, EventHash hash, EventHash parentHash, long hlc) {
        return new CarveEvent(
                hash,
                parentHash,
                hlc,
                schemaHash,
                DUMMY_FINGERPRINT,
                payload,
                DUMMY_SIGNATURE,
                List.of());
    }

    /**
     * Recording {@link Pseudonymizer} : returns {@code "audience:" + plaintext} so tests can assert
     * pseudonymization happened, and tracks the count + categories of calls so tests can assert
     * WHICH fields were pseudonymized.
     */
    static final class RecordingPseudonymizer implements Pseudonymizer {
        final java.util.List<String> calls = new java.util.ArrayList<>();
        final String keyId;

        RecordingPseudonymizer(String keyId) {
            this.keyId = keyId;
        }

        RecordingPseudonymizer() {
            this("audience-test-key");
        }

        @Override
        public String pseudonymize(String category, String plaintext) {
            calls.add(category + ":" + plaintext);
            return "audience-" + category + ":" + plaintext;
        }

        @Override
        public Optional<String> reidentify(String pseudonym, String category) {
            return Optional.empty();
        }

        @Override
        public String keyId() {
            return keyId;
        }
    }

    private static EventHash hashFor(byte[] payload) {
        // Deterministic but distinct per-payload pseudo-hash. We use SHA-256 of the payload
        // so each test's "hash" is at least unique to its payload bytes ; we don't claim it's
        // a real CarveEvent hash (would need the canonical preimage which isn't material here).
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(payload);
            return new EventHash(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] filled(int len, byte b) {
        byte[] out = new byte[len];
        java.util.Arrays.fill(out, b);
        return out;
    }
}
