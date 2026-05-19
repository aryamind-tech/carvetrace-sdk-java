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

import static org.assertj.core.api.Assertions.assertThat;

import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.evidence_ai.proto.ModelRegistrationEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.IdentityPseudonymizer;
import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;

class ModelRegistrationEventDecoderTest {

    private final ModelRegistrationEventDecoder decoder = new ModelRegistrationEventDecoder();

    @Test
    void registration_yields_actor_as_registering_entity_subject_as_model() {
        ModelRegistrationEvent payload =
                ModelRegistrationEvent.newBuilder()
                        .setModelId("acme-credit-v2")
                        .setVersion("2.3.1")
                        .setFramework("pytorch")
                        .setApplicableToDomain("employment")
                        .setRegistrationStatus("ACTIVE")
                        .setRegisteredBy("producer-fingerprint-hex")
                        .setOperatorOrgId("acme-corp")
                        .setModelHash(ByteString.copyFrom(new byte[32]))
                        .setTrainingDatasetHash(ByteString.copyFrom(new byte[32]))
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.MODEL_REGISTRATION, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.actor().type()).isEqualTo("ai_system");
        assertThat(r.actor().id()).isEqualTo("producer-fingerprint-hex");
        assertThat(r.actor().version()).isEqualTo("2.3.1");
        assertThat(r.subject().type()).isEqualTo("model");
        assertThat(r.subject().pseudonymizedId()).isEqualTo("acme-credit-v2");
        assertThat(r.subject().correlationId()).isEqualTo("acme-corp");
        assertThat(r.decision().selectedOption()).isEqualTo("ACTIVE");
        assertThat(r.decision().reasonCodes()).containsExactly("pytorch", "employment");
    }

    @Test
    void public_mode_redacts_registration_notes_but_keeps_status() {
        ModelRegistrationEvent payload =
                ModelRegistrationEvent.newBuilder()
                        .setModelId("m")
                        .setRegistrationStatus("DEPRECATED")
                        .setRegistrationNotes("Internal post-mortem note about why we deprecated")
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.MODEL_REGISTRATION, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.PUBLIC, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.decision().selectedOption()).isEqualTo("DEPRECATED");
        assertThat(r.decision().rationaleSummary()).isEqualTo(PrivacyAnnotation.REDACTED_SENTINEL);
        assertThat(r.annotation().redactedFields()).contains("decision.rationaleSummary");
    }

    @Test
    void model_id_does_not_get_pseudonymized_because_model_is_not_pii() {
        ModelRegistrationEvent payload =
                ModelRegistrationEvent.newBuilder().setModelId("public-model-name").build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.MODEL_REGISTRATION, payload.toByteArray());
        DecoderTestSupport.RecordingPseudonymizer pseudo =
                new DecoderTestSupport.RecordingPseudonymizer();

        DecodedDecisionRecord r = decoder.decode(event, PrivacyMode.AUDITOR, pseudo).get(0);

        // No pseudonymize() calls — model_id is a public identifier, not personal data.
        assertThat(pseudo.calls).isEmpty();
        assertThat(r.subject().pseudonymizedId()).isEqualTo("public-model-name");
    }

    @Test
    void references_expose_training_dataset_hash_and_model_hash() {
        ModelRegistrationEvent payload =
                ModelRegistrationEvent.newBuilder()
                        .setTrainingDatasetHash(ByteString.copyFrom(new byte[32]))
                        .setModelHash(ByteString.copyFrom(new byte[32]))
                        .setApplicableToDomain("biometric")
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.MODEL_REGISTRATION, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.references().datasetHash()).hasSize(64);
        assertThat(r.references().modelArtifactHash()).hasSize(64);
        assertThat(r.references().policyVersion()).isEqualTo("biometric");
    }

    @Test
    void event_type_label_and_schema_hash_match_registry_contract() {
        assertThat(decoder.eventTypeLabel()).isEqualTo("ai.model.registration");
        assertThat(decoder.schemaHash()).isEqualTo(LifecycleSchemaHashes.MODEL_REGISTRATION);
    }

    @Test
    void garbage_payload_without_model_id_or_model_hash_routes_to_raw_fallback() {
        // Operator patch P1.B garbage test : a registration with neither model_id nor
        // model_hash has no model to register. Plausibility routes to RawPayloadFallback with
        // decodeQuality stamped.
        ModelRegistrationEvent emptyShell =
                ModelRegistrationEvent.newBuilder().setFramework("pytorch-only").build();
        CarveEvent garbage =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.MODEL_REGISTRATION, emptyShell.toByteArray());

        java.util.List<DecodedDecisionRecord> records =
                decoder.decode(garbage, PrivacyMode.AUDITOR, IdentityPseudonymizer.INSTANCE);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).decision().label()).isEqualTo("raw_payload");
        assertThat(records.get(0).annotation().decodeQuality())
                .contains(PrivacyAnnotation.DECODE_QUALITY_LIKELY_GARBAGE);
    }
}
