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

import com.carvetrace.protocol.ai.proto.AiInferenceEvent;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.Pseudonymizer;
import com.google.protobuf.InvalidProtocolBufferException;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Decodes {@link AiInferenceEvent} payloads (defined in {@code ai_event.proto}). The richer
 * inference proto with {@code reason_codes} + {@code context_hash}.
 *
 * <p>Distinct from {@link InferenceEventDecoder}, which targets the slimmer {@code InferenceEvent}
 * proto in {@code evidence_ai.proto} (Annex IV-oriented). Per RECON Q3 / operator decision : two
 * decoders, no fusion.
 */
public final class AiInferenceEventDecoder implements PayloadDecoder {

    private static final Logger LOG = Logger.getLogger(AiInferenceEventDecoder.class.getName());

    /** Event-type label matching the convention for compound sub-event dispatch. */
    public static final String EVENT_TYPE = "ai.inference";

    /** Pseudonymizer category for subject identifiers. */
    static final String SUBJECT_CATEGORY = "subject";

    @Override
    public List<DecodedDecisionRecord> decode(
            CarveEvent event, PrivacyMode mode, Pseudonymizer pseudonymizer) {
        AiInferenceEvent payload;
        try {
            payload = AiInferenceEvent.parseFrom(event.payload());
        } catch (InvalidProtocolBufferException e) {
            return List.of();
        }
        // Operator patch P1.B — plausibility check : if BOTH model_id and subject_pseudonym
        // are empty after parse, this is almost certainly garbage that proto3 permissively
        // parsed as a default-instance. Route to raw fallback with the
        // DECODE_QUALITY_LIKELY_GARBAGE annotation so renderers can flag it.
        if (payload.getModelId().isEmpty() && payload.getSubjectPseudonym().isEmpty()) {
            return DecoderSupport.plausibilityFailFallback(
                    event, mode, pseudonymizer, LOG, "ai_inference");
        }

        Actor actor =
                new Actor(
                        "ai_system",
                        payload.getModelId(),
                        DecoderSupport.hex(payload.getModelVersionHash().toByteArray()));

        Subject subject =
                payload.getSubjectPseudonym().isEmpty()
                        ? Subject.UNKNOWN
                        : new Subject(
                                "subject",
                                pseudonymizer.pseudonymize(
                                        SUBJECT_CATEGORY, payload.getSubjectPseudonym()),
                                "");

        java.util.List<String> redactedFields = new java.util.ArrayList<>();
        String selectedOption = payload.getDecision();
        String rationaleSummary = ""; // AiInferenceEvent doesn't carry rationale ; left empty
        List<String> reasonCodes = payload.getReasonCodesList();
        if (DecoderSupport.redactFreeText(mode)) {
            if (!payload.getDecision().isEmpty()) {
                selectedOption = PrivacyAnnotation.REDACTED_SENTINEL;
                redactedFields.add("decision.selectedOption");
            }
            if (!reasonCodes.isEmpty()) {
                reasonCodes = List.of(PrivacyAnnotation.REDACTED_SENTINEL);
                redactedFields.add("decision.reasonCodes");
            }
        }
        Decision decision =
                new Decision(
                        EVENT_TYPE,
                        selectedOption,
                        payload.getConfidence(),
                        reasonCodes,
                        rationaleSummary);

        References references =
                new References(
                        "",
                        DecoderSupport.hex(payload.getModelVersionHash().toByteArray()),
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
                        DecoderSupport.annotation(mode, redactedFields, pseudonymizer.keyId())));
    }

    @Override
    public String eventTypeLabel() {
        return EVENT_TYPE;
    }

    @Override
    public byte[] schemaHash() {
        return LifecycleSchemaHashes.AI_INFERENCE;
    }
}
