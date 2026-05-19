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
import com.carvetrace.protocol.time.HybridLogicalClock;
import com.carvetrace.sdk.pii.Pseudonymizer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.List;
import java.util.logging.Logger;

/**
 * Shared helpers used by every decoder : hex encoding, payload SHA-256, HLC-to-Instant conversion,
 * integrity-block construction, and redaction-list builder for public mode. Package private — not
 * part of the public decoder SPI.
 */
final class DecoderSupport {

    private DecoderSupport() {}

    /** Lowercase hex of an arbitrary byte array. Empty byte array → empty string. */
    static String hex(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }

    /** SHA-256 of the payload bytes, hex-encoded. */
    static String payloadSha256Hex(byte[] payload) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(payload));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM missing SHA-256", e);
        }
    }

    /** Build the {@link Integrity} block for an event. */
    static Integrity integrity(CarveEvent event) {
        return new Integrity(
                payloadSha256Hex(event.payload()),
                event.parentHash() == null ? "" : hex(event.parentHash().toByteArray()),
                hex(event.producerSignature()));
    }

    /** Convert an HLC timestamp to an {@link Instant} via the documented physical-time split. */
    static Instant hlcToInstant(long hlc) {
        long[] decoded = HybridLogicalClock.decode(hlc);
        return Instant.ofEpochMilli(decoded[0]);
    }

    /** Convert an HLC timestamp to ISO-8601 UTC text (e.g., for {@link HumanOversight}). */
    static String hlcToIso(long hlc) {
        return HybridLogicalClock.toIso8601(hlc);
    }

    /** Returns true when the privacy mode demands redaction of free-text fields. */
    static boolean redactFreeText(PrivacyMode mode) {
        return mode == PrivacyMode.PUBLIC;
    }

    /** Public-mode redaction sentinel — single source of truth. */
    static String redactedOrPassThrough(PrivacyMode mode, String original) {
        return redactFreeText(mode) ? PrivacyAnnotation.REDACTED_SENTINEL : original;
    }

    /** Same for repeated string fields (reason_codes etc.). */
    static List<String> redactedOrPassThroughList(PrivacyMode mode, List<String> original) {
        if (redactFreeText(mode)) {
            return original.isEmpty() ? List.of() : List.of(PrivacyAnnotation.REDACTED_SENTINEL);
        }
        return List.copyOf(original);
    }

    /**
     * Build the per-record annotation. Decoders pass the field names they redacted (qualified by
     * struct, e.g. {@code "decision.rationaleSummary"}).
     */
    static PrivacyAnnotation annotation(
            PrivacyMode mode, java.util.List<String> redactedFields, String pseudonymizerKeyId) {
        if (!redactFreeText(mode)) {
            return new PrivacyAnnotation(mode, List.of(), pseudonymizerKeyId);
        }
        return new PrivacyAnnotation(mode, redactedFields, pseudonymizerKeyId);
    }

    /**
     * Operator patch P1.B — plausibility-check fallback. When a first-class decoder parses its
     * payload successfully but finds the essential fields all empty (proto3 permissively parsed
     * garbage as a default-instance), the decoder routes to {@link RawPayloadFallbackDecoder} via
     * this helper, stamping the result with the {@link
     * PrivacyAnnotation#DECODE_QUALITY_LIKELY_GARBAGE} signal so renderers can flag the record for
     * the auditor.
     *
     * <p>Logs a structured WARN identifying the schema label so an operator can spot a flood of
     * plausibility failures (which would indicate either a real producer bug emitting empty
     * payloads, OR a schema_hash collision with a different proto shape — both warrant
     * investigation).
     */
    static List<DecodedDecisionRecord> plausibilityFailFallback(
            CarveEvent event,
            PrivacyMode mode,
            Pseudonymizer pseudonymizer,
            Logger log,
            String schemaLabel) {
        log.warning(
                "decoder.plausibility_check_failed schema="
                        + schemaLabel
                        + " event_hash="
                        + shortHex(event.hash().toByteArray())
                        + " reason=all_essential_fields_empty"
                        + " routing_to=raw_payload_fallback");
        return RawPayloadFallbackDecoder.INSTANCE.decode(event, mode, pseudonymizer).stream()
                .map(
                        r ->
                                r.withAnnotation(
                                        r.annotation()
                                                .withDecodeQuality(
                                                        PrivacyAnnotation
                                                                .DECODE_QUALITY_LIKELY_GARBAGE)))
                .toList();
    }

    private static String shortHex(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return "(empty)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(4, bytes.length); i++) {
            sb.append(String.format("%02x", bytes[i] & 0xff));
        }
        if (bytes.length > 4) sb.append("…");
        return sb.toString();
    }
}
