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

import com.carvetrace.protocol.ai.proto.HumanOversightEvent;
import com.carvetrace.protocol.ai.proto.OversightAction;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.Pseudonymizer;
import com.google.protobuf.InvalidProtocolBufferException;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Decodes {@link HumanOversightEvent} payloads. The reviewer's action + rationale becomes a {@link
 * HumanOversight} block on the {@link DecodedDecisionRecord}, with the reviewer ID pseudonymized
 * through the audience-scoped {@link Pseudonymizer}.
 *
 * <p>The {@link Subject} is set to {@code UNKNOWN} because the oversight event references the
 * reviewed inference by hash ({@code inference_event_hash}), not by subject directly — the subject
 * is on the linked inference. The downstream renderer (Phase 4) joins the two via {@link
 * References#payloadHash()} as a navigation hint.
 */
public final class HumanOversightEventDecoder implements PayloadDecoder {

    private static final Logger LOG = Logger.getLogger(HumanOversightEventDecoder.class.getName());

    public static final String EVENT_TYPE = "ai.human_oversight";

    static final String REVIEWER_CATEGORY = "reviewer";

    @Override
    public List<DecodedDecisionRecord> decode(
            CarveEvent event, PrivacyMode mode, Pseudonymizer pseudonymizer) {
        HumanOversightEvent payload;
        try {
            payload = HumanOversightEvent.parseFrom(event.payload());
        } catch (InvalidProtocolBufferException e) {
            return List.of();
        }
        // Operator patch P1.B — plausibility check : an oversight event without an
        // inference_event_hash is meaningless (it can't reference the inference it reviews).
        // Route to raw fallback.
        if (payload.getInferenceEventHash().isEmpty()) {
            return DecoderSupport.plausibilityFailFallback(
                    event, mode, pseudonymizer, LOG, "human_oversight");
        }

        Actor actor =
                new Actor("human", "", ""); // reviewer details are in the HumanOversight block

        Subject subject = Subject.UNKNOWN; // linked via inference_event_hash, not directly

        java.util.List<String> redactedFields = new java.util.ArrayList<>();
        String overrideDecision = payload.getOverrideDecision();
        if (DecoderSupport.redactFreeText(mode) && !overrideDecision.isEmpty()) {
            overrideDecision = PrivacyAnnotation.REDACTED_SENTINEL;
            redactedFields.add("decision.selectedOption");
        }
        Decision decision =
                new Decision(
                        EVENT_TYPE,
                        overrideDecision,
                        Double.NaN, // oversight has no confidence
                        List.of(),
                        ""); // rationale lives on the HumanOversight block, not Decision

        References references =
                new References("", "", "", DecoderSupport.payloadSha256Hex(event.payload()));

        String reviewerPseudo =
                payload.getReviewerId().isEmpty()
                        ? ""
                        : pseudonymizer.pseudonymize(REVIEWER_CATEGORY, payload.getReviewerId());
        String rationale = payload.getRationale();
        if (DecoderSupport.redactFreeText(mode) && !rationale.isEmpty()) {
            rationale = PrivacyAnnotation.REDACTED_SENTINEL;
            redactedFields.add("oversight.rationale");
        }
        HumanOversight oversight =
                new HumanOversight(
                        reviewerPseudo,
                        mapAction(payload.getAction()),
                        rationale,
                        DecoderSupport.hlcToIso(payload.getReviewedHlc()));

        return List.of(
                new DecodedDecisionRecord(
                        DecoderSupport.hex(event.hash().toByteArray()),
                        DecoderSupport.hlcToInstant(event.hlc()),
                        actor,
                        subject,
                        decision,
                        references,
                        Optional.of(oversight),
                        DecoderSupport.integrity(event),
                        DecoderSupport.annotation(mode, redactedFields, pseudonymizer.keyId())));
    }

    private static String mapAction(OversightAction action) {
        if (action == null) {
            return "";
        }
        return switch (action) {
            case APPROVE -> "approve";
            case OVERRIDE -> "override";
            case ESCALATE -> "escalate";
            case DEFER -> "defer";
            case OVERSIGHT_ACTION_UNSPECIFIED, UNRECOGNIZED -> "";
        };
    }

    @Override
    public String eventTypeLabel() {
        return EVENT_TYPE;
    }

    @Override
    public byte[] schemaHash() {
        return LifecycleSchemaHashes.HUMAN_OVERSIGHT;
    }
}
