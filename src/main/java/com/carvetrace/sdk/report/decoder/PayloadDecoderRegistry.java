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

import com.google.protobuf.ByteString;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Registry that maps proto schema_hash bytes AND event-type strings to {@link PayloadDecoder}
 * instances. Indexed by both so the same registry can serve :
 *
 * <ul>
 *   <li><b>Top-level CarveEvent dispatch</b> — keyed by {@link
 *       com.carvetrace.protocol.event.CarveEvent#schemaHash()} (32-byte SHA-256).
 *   <li><b>Compound sub-event dispatch</b> — keyed by {@code SubEvent.event_type} (free-form string
 *       set by the producer, conventionally matching {@link PayloadDecoder#eventTypeLabel()}).
 * </ul>
 *
 * <p>Use {@link #withDefaults()} to obtain a registry pre-populated with the v0.4 first-class
 * decoders + the compound + raw-fallback wirings.
 */
public final class PayloadDecoderRegistry {

    /** Indexed by schema_hash for top-level CarveEvent dispatch. */
    private final Map<ByteString, PayloadDecoder> bySchemaHash = new HashMap<>();

    /** Indexed by event_type label for compound sub-event dispatch. */
    private final Map<String, PayloadDecoder> byEventType = new HashMap<>();

    /** Fallback decoder when no schema_hash / event_type match — never null. */
    private PayloadDecoder fallback = RawPayloadFallbackDecoder.INSTANCE;

    /** Build a registry pre-populated with the 5 first-class decoders + compound + fallback. */
    public static PayloadDecoderRegistry withDefaults() {
        PayloadDecoderRegistry r = new PayloadDecoderRegistry();
        r.register(new AiInferenceEventDecoder());
        r.register(new HumanOversightEventDecoder());
        r.register(new BiometricMatchEventDecoder());
        r.register(new ModelRegistrationEventDecoder());
        r.register(new InferenceEventDecoder());
        // CompoundPayloadDecoder is registered separately because it needs a back-reference to
        // the same registry (so it can dispatch sub-events).
        r.registerCompound(new CompoundPayloadDecoder(r));
        return r;
    }

    /**
     * Register a decoder. Both indexes are populated when the decoder declares a {@code
     * schemaHash() != null} (top-level decoders) ; the {@code byEventType} index is always
     * populated.
     */
    public void register(PayloadDecoder decoder) {
        if (decoder.schemaHash() != null) {
            bySchemaHash.put(ByteString.copyFrom(decoder.schemaHash()), decoder);
        }
        byEventType.put(decoder.eventTypeLabel(), decoder);
    }

    /** Register the compound decoder. Same shape as {@link #register} ; explicit for clarity. */
    public void registerCompound(CompoundPayloadDecoder decoder) {
        byEventType.put(decoder.eventTypeLabel(), decoder);
    }

    /** Replace the default fallback ({@link RawPayloadFallbackDecoder}). Rarely needed. */
    public void setFallback(PayloadDecoder fallback) {
        if (fallback == null) {
            throw new IllegalArgumentException("fallback must not be null");
        }
        this.fallback = fallback;
    }

    /** Look up by schema_hash. Returns the fallback when not found. */
    public PayloadDecoder forSchemaHash(byte[] schemaHash) {
        if (schemaHash == null) {
            return fallback;
        }
        PayloadDecoder d = bySchemaHash.get(ByteString.copyFrom(schemaHash));
        return d == null ? fallback : d;
    }

    /** Look up by event_type (for compound sub-event dispatch). Returns empty when not found. */
    public Optional<PayloadDecoder> forEventType(String eventType) {
        if (eventType == null || eventType.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(byEventType.get(eventType));
    }

    /** The fallback decoder, exposed so compound dispatch can use it for unknown sub-events. */
    public PayloadDecoder fallback() {
        return fallback;
    }

    /** Count of first-class decoders (schema_hash-indexed). For test assertions / observability. */
    public int firstClassCount() {
        return bySchemaHash.size();
    }
}
