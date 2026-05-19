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
import com.carvetrace.protocol.evidence_ai.proto.InferenceEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.Pseudonymizer;
import com.google.protobuf.InvalidProtocolBufferException;
import java.util.List;
import java.util.Optional;

/**
 * Decodes {@link InferenceEvent} payloads (the slim Annex-IV variant in {@code evidence_ai.proto}).
 * Distinct from {@link AiInferenceEventDecoder}, which targets the richer {@link
 * com.carvetrace.protocol.ai.proto.AiInferenceEvent} in {@code ai_event.proto}.
 *
 * <p>Per RECON Q3 / operator decision : two decoders, no fusion. The slim variant maps to a minimal
 * {@link DecodedDecisionRecord} where {@code reasonCodes} and {@code rationaleSummary} remain empty
 * (the source proto carries neither).
 *
 * <p>The slim proto's {@code context} map MAY carry a {@code user_pseudonym} or similar key per the
 * proto comment ; this decoder surfaces the entire map verbatim (no key-by-key pseudonymization)
 * because the SDK conventionally applies the producer-side pseudonymizer before write.
 * Audience-scoped re-pseudonymization is applied only to the conventional {@code subject_pseudonym}
 * key, if present.
 */
public final class InferenceEventDecoder implements PayloadDecoder {

    private static final java.util.logging.Logger LOG =
            java.util.logging.Logger.getLogger(InferenceEventDecoder.class.getName());

    public static final String EVENT_TYPE = "ai.inference.slim";

    static final String SUBJECT_CATEGORY = "subject";

    /** Conventional context map key for the subject pseudonym, when present. */
    private static final String CONTEXT_KEY_SUBJECT = "subject_pseudonym";

    @Override
    public List<DecodedDecisionRecord> decode(
            CarveEvent event, PrivacyMode mode, Pseudonymizer pseudonymizer) {
        InferenceEvent payload;
        try {
            payload = InferenceEvent.parseFrom(event.payload());
        } catch (InvalidProtocolBufferException e) {
            return List.of();
        }
        // Operator patch P1.B — plausibility check : slim inference without model_id_ref AND
        // without input_hash is meaningless. Route to raw fallback.
        if (payload.getModelIdRef().isEmpty() && payload.getInputHash().isEmpty()) {
            return DecoderSupport.plausibilityFailFallback(
                    event, mode, pseudonymizer, LOG, "inference_slim");
        }

        Actor actor = new Actor("ai_system", payload.getModelIdRef(), "");

        String contextSubject = payload.getContextMap().getOrDefault(CONTEXT_KEY_SUBJECT, "");
        Subject subject =
                contextSubject.isEmpty()
                        ? Subject.UNKNOWN
                        : new Subject(
                                "subject",
                                pseudonymizer.pseudonymize(SUBJECT_CATEGORY, contextSubject),
                                "");

        // The slim variant has no decision label or confidence — the verifier only sees that an
        // inference happened, with input/output hashes. Treat as a "fired" decision with empty
        // detail ; the auditor reads the hashes for content drill-down.
        Decision decision =
                new Decision(EVENT_TYPE, "inference_recorded", Double.NaN, List.of(), "");

        References references =
                new References(
                        "",
                        DecoderSupport.hex(payload.getInputHash().toByteArray()),
                        "",
                        DecoderSupport.payloadSha256Hex(event.payload()));

        return List.of(
                new DecodedDecisionRecord(
                        DecoderSupport.hex(event.hash().toByteArray()),
                        DecoderSupport.hlcToInstant(event.hlc()),
                        actor,
                        subject,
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
        return LifecycleSchemaHashes.INFERENCE;
    }
}
