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
import com.carvetrace.protocol.ai.proto.DecisionSource;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.Pseudonymizer;
import com.google.protobuf.InvalidProtocolBufferException;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Decodes {@link AiInferenceEvent} payloads (defined in {@code ai_event.proto}). The richer
 * inference proto with {@code reason_codes} + {@code context_hash} + (CARVETRACE.LLM.PARITY
 * 2026-06-02) {@code input_blob_hash}, {@code output_blob_hash}, {@code governing_policy_hash} and
 * {@code decision_source} for opaque LLM observability.
 *
 * <p>Distinct from {@link InferenceEventDecoder}, which targets the slimmer {@code InferenceEvent}
 * proto in {@code evidence_ai.proto} (Annex IV-oriented). Per RECON Q3 / operator decision : two
 * decoders, no fusion.
 *
 * <p><b>Opaque-output semantics</b> : when {@link DecisionSource#DECISION_SOURCE_NOT_DECLARED} the
 * producer chose not to extract structured fields from a blob output. If {@code decision} is also
 * empty the decoder surfaces a first-class {@code "(opaque output, no operator-declared decision)"}
 * record so the event remains visible without lying about decoded fields. If {@code decision} IS
 * filled (operator left {@code decision_source} default but provided the value anyway) the decoder
 * respects the supplied decision — the "opaque" sentinel applies ONLY when the decision string is
 * genuinely empty.
 */
public final class AiInferenceEventDecoder implements PayloadDecoder {

    private static final Logger LOG = Logger.getLogger(AiInferenceEventDecoder.class.getName());

    /** Event-type label matching the convention for compound sub-event dispatch. */
    public static final String EVENT_TYPE = "ai.inference";

    /** Pseudonymizer category for subject identifiers. */
    static final String SUBJECT_CATEGORY = "subject";

    /**
     * First-class verdict surfaced when the producer declared an opaque output without supplying a
     * structured decision. Cohesive with chantier Y' (2026-05-26) : the renderers filter the {@code
     * "undecoded_schema_hash=..."} sentinel ; this is the HONEST replacement for events the
     * producer marks as opaque-by-design.
     */
    static final String OPAQUE_OUTPUT_VERDICT = "(opaque output, no operator-declared decision)";

    @Override
    public List<DecodedDecisionRecord> decode(
            CarveEvent event, PrivacyMode mode, Pseudonymizer pseudonymizer) {
        AiInferenceEvent payload;
        try {
            payload = AiInferenceEvent.parseFrom(event.payload());
        } catch (InvalidProtocolBufferException e) {
            return List.of();
        }
        // Operator patch P1.B + CARVETRACE.LLM.PARITY relaxation — plausibility check : route to
        // raw fallback only when model_id AND subject_pseudonym AND output_blob_hash are ALL
        // empty. An opaque LLM event with only output_blob_hash populated is INTENTIONAL — not
        // garbage. The previous (model_id && subject_pseudonym empty) check would have wrongly
        // routed such events to the "undecoded" path that Y' filters out of visibility.
        boolean hasOutputBlobHash = payload.getOutputBlobHash().size() == 32;
        if (payload.getModelId().isEmpty()
                && payload.getSubjectPseudonym().isEmpty()
                && !hasOutputBlobHash) {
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
        // CARVETRACE.LLM.PARITY — honest opaque verdict. The substitution applies ONLY when
        // decision_source is NOT_DECLARED AND the decision string is genuinely empty. An
        // operator who leaves decision_source at the proto3 default but still fills `decision`
        // gets their decision through as-is — robustness against accidental opaque-flagging.
        if (payload.getDecisionSource() == DecisionSource.DECISION_SOURCE_NOT_DECLARED
                && selectedOption.isEmpty()) {
            selectedOption = OPAQUE_OUTPUT_VERDICT;
        }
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

        // CARVETRACE.LAW_INDEPENDENCE Phase D4 (parity surfacing) — populate the three
        // References slots from the signed inference fields so the per-decision dossier can
        // render the InferTrust-parity tuple (model_binary_hash / input_feature_hash /
        // policy_hash) WITHOUT re-parsing the chain at render time. Each slot is hex when the
        // raw bytes are non-empty, "" otherwise — the renderer omits empty rows so it never
        // fabricates a hash that isn't on the signed payload.
        References references =
                new References(
                        payload.getInputBlobHash().isEmpty()
                                ? ""
                                : DecoderSupport.hex(payload.getInputBlobHash().toByteArray()),
                        DecoderSupport.hex(payload.getModelVersionHash().toByteArray()),
                        payload.getGoverningPolicyHash().isEmpty()
                                ? ""
                                : DecoderSupport.hex(
                                        payload.getGoverningPolicyHash().toByteArray()),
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
