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

import com.carvetrace.protocol.compound.proto.CompoundPayload;
import com.carvetrace.protocol.compound.proto.SubEvent;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.event.EventHash;
import com.carvetrace.protocol.event.MultiPartyMode;
import com.carvetrace.sdk.pii.Pseudonymizer;
import com.google.protobuf.InvalidProtocolBufferException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Unpacks a {@link CompoundPayload} envelope into N {@link DecodedDecisionRecord}s — one per
 * sub-event, each decoded by its own registered decoder.
 *
 * <p>Per RECON Q2 / operator decision : <b>recursion is capped at depth 1</b>. If a sub-event is
 * itself a compound, it is decoded by {@link RawPayloadFallbackDecoder} and a structured WARN is
 * logged ({@code compound.nested_compound_detected}). This prevents chain-bomb pathological inputs
 * (compound-of-compound-of-...) from exploding the renderer.
 *
 * <p>Sub-event dispatch uses {@link SubEvent#getEventType()} (the producer-set event-type label)
 * rather than a schema_hash — the {@link CompoundPayload} wire format does not carry per-sub-event
 * schema_hashes. Decoders MUST register both a {@code schemaHash()} for top-level dispatch AND an
 * {@code eventTypeLabel()} matching what producers set on {@code SubEvent.event_type} for sub-event
 * dispatch.
 *
 * <p>Each constructed synthetic sub-event reuses the parent CarveEvent's metadata (hash, hlc,
 * signature, ...) and substitutes the sub-event's payload bytes. The decoded records inherit the
 * parent's recordId so an auditor can trace a sub-record back to its compound envelope on the
 * chain.
 */
public final class CompoundPayloadDecoder implements PayloadDecoder {

    private static final Logger LOG = Logger.getLogger(CompoundPayloadDecoder.class.getName());

    /** Event-type label — matches the SDK convention for compound-event dispatch. */
    public static final String EVENT_TYPE = "compound";

    /** Magic prefix from CompoundEventCodec — sub-event payload bytes follow after this. */
    private static final byte[] MAGIC = "OCP1".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    private final PayloadDecoderRegistry registry;

    public CompoundPayloadDecoder(PayloadDecoderRegistry registry) {
        this.registry = registry;
    }

    @Override
    public List<DecodedDecisionRecord> decode(
            CarveEvent event, PrivacyMode mode, Pseudonymizer pseudonymizer) {
        byte[] payload = event.payload();
        if (payload.length < MAGIC.length) {
            return List.of();
        }
        // Strip the OCP1 magic prefix before parsing the proto. CompoundEventCodec.MAGIC == "OCP1".
        byte[] protoBytes = new byte[payload.length - MAGIC.length];
        for (int i = 0; i < MAGIC.length; i++) {
            if (payload[i] != MAGIC[i]) {
                // Not actually a compound — fall back to raw.
                return RawPayloadFallbackDecoder.INSTANCE.decode(event, mode, pseudonymizer);
            }
        }
        System.arraycopy(payload, MAGIC.length, protoBytes, 0, protoBytes.length);

        CompoundPayload compound;
        try {
            compound = CompoundPayload.parseFrom(protoBytes);
        } catch (InvalidProtocolBufferException e) {
            return List.of();
        }

        List<DecodedDecisionRecord> out = new ArrayList<>(compound.getSubEventsCount());
        for (SubEvent sub : compound.getSubEventsList()) {
            Optional<PayloadDecoder> subDecoderOpt = registry.forEventType(sub.getEventType());
            PayloadDecoder subDecoder = subDecoderOpt.orElse(registry.fallback());
            if (subDecoder instanceof CompoundPayloadDecoder) {
                LOG.warning(
                        "compound.nested_compound_detected"
                                + " parent_event_hash="
                                + shortHex(event.hash().toByteArray())
                                + " sub_event_type="
                                + sub.getEventType()
                                + " treating_as_opaque depth_cap=1");
                out.addAll(
                        RawPayloadFallbackDecoder.INSTANCE.decode(
                                syntheticEvent(event, sub), mode, pseudonymizer));
                continue;
            }
            out.addAll(subDecoder.decode(syntheticEvent(event, sub), mode, pseudonymizer));
        }
        return out;
    }

    @Override
    public String eventTypeLabel() {
        return EVENT_TYPE;
    }

    @Override
    public byte[] schemaHash() {
        // Compound dispatch happens via the parent CarveEvent's event_type / OCP1 magic, not
        // via a schema_hash registry hit.
        return null;
    }

    /**
     * Build a synthetic CarveEvent that carries the sub-event's payload bytes but the parent's
     * envelope metadata. This is what gets fed to the per-sub decoder.
     *
     * <p>See {@code carvetrace/TECHNICAL_DEBT.md} <b>TD-006</b> — the synthetic event deliberately
     * reuses the parent's {@code schemaHash} because sub-events have no schema_hash of their own.
     * Sub-decoders that consult {@code event.schemaHash()} directly would see the parent's hash,
     * not the sub's. The current decoder set dispatches off {@code event_type} (not schemaHash), so
     * this is safe today, but a future decoder that reads schemaHash directly must account for this
     * precedence rule.
     */
    private static CarveEvent syntheticEvent(CarveEvent parent, SubEvent sub) {
        return new CarveEvent(
                parent.hash(),
                parent.parentHash(),
                parent.hlc(),
                // Reuse parent's schema_hash — the sub-event's identity is its event_type, not a
                // schema_hash. The decoder dispatched off event_type doesn't actually consult
                // event.schemaHash() in its decode path, so this is safe.
                parent.schemaHash(),
                parent.producerKeyFingerprint(),
                sub.getPayload().toByteArray(),
                parent.producerSignature(),
                List.<EventHash>of(),
                MultiPartyMode.NONE,
                List.<byte[]>of(),
                List.of(parent.producerSignature()),
                0);
    }

    private static String shortHex(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return "(empty)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(8, bytes.length); i++) {
            sb.append(String.format("%02x", bytes[i] & 0xff));
        }
        if (bytes.length > 8) sb.append("…");
        return sb.toString();
    }
}
