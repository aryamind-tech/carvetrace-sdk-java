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
import java.util.Objects;

/**
 * Public entry point of the payload decoder layer. Wraps a {@link PayloadDecoderRegistry} and
 * forwards calls to the right decoder based on the {@link CarveEvent#schemaHash()}.
 *
 * <p>Typical Phase 2 / Phase 3 wiring :
 *
 * <pre>{@code
 * PayloadDecoderService service = PayloadDecoderService.withDefaults();
 * for (IndexedCarveEvent ie : reader.events(since, until)) {
 *     for (DecodedDecisionRecord rec : service.decode(ie.event(), PrivacyMode.AUDITOR, hmac)) {
 *         // ... feed into RepresentativeSample builder
 *     }
 * }
 * }</pre>
 *
 * <p>The service is stateless — safe to share across threads. The injected {@link Pseudonymizer} is
 * the only per-report variable.
 */
public final class PayloadDecoderService {

    private final PayloadDecoderRegistry registry;

    public PayloadDecoderService(PayloadDecoderRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    /** Convenience : new service backed by {@link PayloadDecoderRegistry#withDefaults()}. */
    public static PayloadDecoderService withDefaults() {
        return new PayloadDecoderService(PayloadDecoderRegistry.withDefaults());
    }

    /**
     * Decode one CarveEvent into one or more {@link DecodedDecisionRecord}s. Always returns a
     * non-null list ; empty when the payload is unparseable, singleton for non-compound payloads,
     * N-element for compound payloads with N sub-events.
     *
     * @param event the source event. Decoder is dispatched off {@link CarveEvent#schemaHash()}.
     * @param mode the privacy mode (controls redaction of free-text fields).
     * @param pseudonymizer audience-scoped pseudonymizer ({@link IdentityPseudonymizer} for {@link
     *     PrivacyMode#INTERNAL}).
     * @return list of decoded records.
     */
    public java.util.List<DecodedDecisionRecord> decode(
            CarveEvent event, PrivacyMode mode, Pseudonymizer pseudonymizer) {
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(pseudonymizer, "pseudonymizer");

        // First : try to dispatch by event_type for compound envelopes. The compound decoder
        // expects the parent payload to start with the OCP1 magic.
        if (looksLikeCompound(event)) {
            return registry.forEventType(CompoundPayloadDecoder.EVENT_TYPE)
                    .orElse(registry.fallback())
                    .decode(event, mode, pseudonymizer);
        }
        // Otherwise dispatch by schema_hash.
        return registry.forSchemaHash(event.schemaHash()).decode(event, mode, pseudonymizer);
    }

    /** Expose the registry for advanced wiring (e.g., adding domain-specific decoders). */
    public PayloadDecoderRegistry registry() {
        return registry;
    }

    /**
     * Cheap pre-check : a compound envelope starts with the 4-byte "OCP1" magic (see {@code
     * CompoundEventCodec.MAGIC}). Lets the service skip schema_hash dispatch when the payload is
     * obviously a compound regardless of its schema_hash registration.
     *
     * <p>See {@code carvetrace/TECHNICAL_DEBT.md} <b>TD-006</b> — this OCP1 short-circuit BEFORE
     * schema_hash dispatch is an invariant precedence rule. Changing it requires the deliberate
     * follow-up steps documented in TD-006.
     */
    private static boolean looksLikeCompound(CarveEvent event) {
        byte[] p = event.payload();
        return p.length >= 4 && p[0] == 'O' && p[1] == 'C' && p[2] == 'P' && p[3] == '1';
    }
}
