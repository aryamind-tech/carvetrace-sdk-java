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
import com.carvetrace.protocol.evidence_ai.proto.ModelRegistrationEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.Pseudonymizer;
import com.google.protobuf.InvalidProtocolBufferException;
import java.util.List;
import java.util.Optional;

/**
 * Decodes {@link ModelRegistrationEvent} payloads. Surfaces the registered model as a
 * "registration" decision : actor = the registering entity, subject = the registered model itself,
 * decision = the registration status ({@code "ACTIVE" | "DEPRECATED" | "WITHDRAWN"}).
 *
 * <p>Registration events carry no subject pseudonym (the model is the subject, not a person), so
 * the pseudonymizer is unused — included on the signature for SPI consistency.
 */
public final class ModelRegistrationEventDecoder implements PayloadDecoder {

    private static final java.util.logging.Logger LOG =
            java.util.logging.Logger.getLogger(ModelRegistrationEventDecoder.class.getName());

    public static final String EVENT_TYPE = "ai.model.registration";

    @Override
    public List<DecodedDecisionRecord> decode(
            CarveEvent event, PrivacyMode mode, Pseudonymizer pseudonymizer) {
        ModelRegistrationEvent payload;
        try {
            payload = ModelRegistrationEvent.parseFrom(event.payload());
        } catch (InvalidProtocolBufferException e) {
            return List.of();
        }
        // Operator patch P1.B — plausibility check : a registration without model_id AND
        // without model_hash is meaningless. Route to raw fallback.
        if (payload.getModelId().isEmpty() && payload.getModelHash().isEmpty()) {
            return DecoderSupport.plausibilityFailFallback(
                    event, mode, pseudonymizer, LOG, "model_registration");
        }

        Actor actor = new Actor("ai_system", payload.getRegisteredBy(), payload.getVersion());

        // Subject is the model itself ; carry the model_id as the "subject id" so a renderer
        // can group by model. No pseudonymization needed — models are not personal data.
        Subject subject = new Subject("model", payload.getModelId(), payload.getOperatorOrgId());

        java.util.List<String> redactedFields = new java.util.ArrayList<>();
        String registrationStatus = payload.getRegistrationStatus();
        String notes = payload.getRegistrationNotes();
        if (DecoderSupport.redactFreeText(mode)) {
            if (!notes.isEmpty()) {
                notes = PrivacyAnnotation.REDACTED_SENTINEL;
                redactedFields.add("decision.rationaleSummary");
            }
        }
        Decision decision =
                new Decision(
                        EVENT_TYPE,
                        registrationStatus,
                        Double.NaN,
                        List.of(payload.getFramework(), payload.getApplicableToDomain()),
                        notes);

        References references =
                new References(
                        DecoderSupport.hex(payload.getTrainingDatasetHash().toByteArray()),
                        DecoderSupport.hex(payload.getModelHash().toByteArray()),
                        payload.getApplicableToDomain(),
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
        return LifecycleSchemaHashes.MODEL_REGISTRATION;
    }
}
