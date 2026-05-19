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
import com.carvetrace.sdk.pii.Pseudonymizer;
import java.util.List;
import java.util.Optional;

/**
 * Catch-all decoder for events whose {@code schema_hash} is not registered in the {@link
 * PayloadDecoderRegistry}. Produces a minimal {@link DecodedDecisionRecord} carrying the payload's
 * SHA-256 hash so the auditor can drill back to the chain bytes even when the proto shape is
 * unknown to the verifier.
 *
 * <p>Per RECON Q5 / operator decision (option c) : the v0.4 rich-reports release ships first-class
 * decoders for 5 named protos ; the remaining AI event protos ({@code AiSessionStarted}, {@code
 * AiSessionEnded}, {@code DatasetReferenceEvent}, {@code BiasMonitoringEvent}) — plus any
 * third-party / domain-specific proto a customer brings — fall through to this decoder. Documented
 * explicitly in {@code SHIP_RICH_REPORTS.md}.
 *
 * <p>The {@link Decision#label()} is {@code "raw_payload"} and the {@link
 * Decision#selectedOption()} carries {@code "undecoded_schema_hash=<short hex>"} so renderers make
 * the gap visible to auditors rather than hiding it.
 */
public final class RawPayloadFallbackDecoder implements PayloadDecoder {

    /** Event-type label, used when the fallback handles a compound sub-event with no decoder. */
    public static final String EVENT_TYPE = "raw_payload";

    /** Singleton — no state. */
    public static final RawPayloadFallbackDecoder INSTANCE = new RawPayloadFallbackDecoder();

    private RawPayloadFallbackDecoder() {}

    @Override
    public List<DecodedDecisionRecord> decode(
            CarveEvent event, PrivacyMode mode, Pseudonymizer pseudonymizer) {
        String schemaHashShort = shortHex(event.schemaHash());
        String payloadHash = DecoderSupport.payloadSha256Hex(event.payload());
        Decision decision =
                new Decision(
                        EVENT_TYPE,
                        "undecoded_schema_hash=" + schemaHashShort,
                        Double.NaN,
                        List.of(),
                        "");

        References references = new References("", "", "", payloadHash);

        return List.of(
                new DecodedDecisionRecord(
                        DecoderSupport.hex(event.hash().toByteArray()),
                        DecoderSupport.hlcToInstant(event.hlc()),
                        Actor.UNKNOWN,
                        Subject.UNKNOWN,
                        decision,
                        references,
                        Optional.empty(),
                        DecoderSupport.integrity(event),
                        DecoderSupport.annotation(mode, List.of(), pseudonymizer.keyId())));
    }

    @Override
    public String eventTypeLabel() {
        return EVENT_TYPE;
    }

    @Override
    public byte[] schemaHash() {
        // Fallback decoder is dispatched by absence-of-match in the registry, not by schema_hash.
        return null;
    }

    private static String shortHex(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "(empty)";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(8, bytes.length); i++) {
            sb.append(String.format("%02x", bytes[i] & 0xff));
        }
        if (bytes.length > 8) sb.append("…");
        return sb.toString();
    }
}
