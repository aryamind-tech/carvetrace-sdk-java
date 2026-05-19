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

import com.carvetrace.protocol.ai.proto.HumanOversightEvent;
import com.carvetrace.protocol.ai.proto.OversightAction;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pii.IdentityPseudonymizer;
import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;

class HumanOversightEventDecoderTest {

    private final HumanOversightEventDecoder decoder = new HumanOversightEventDecoder();

    /**
     * Plausibility-required field for HumanOversightEvent (operator patch P1.B). An oversight
     * without {@code inference_event_hash} is semantically meaningless (no reference to the
     * inference it reviews) and the decoder routes such payloads to RawPayloadFallback. Every
     * fixture in this class populates this field with a 32-zero-byte dummy ; the seam-specific
     * assertion in each test is unaffected.
     */
    private static final ByteString DUMMY_INFERENCE_HASH = ByteString.copyFrom(new byte[32]);

    @Test
    void valid_oversight_yields_human_oversight_block() {
        HumanOversightEvent payload =
                HumanOversightEvent.newBuilder()
                        .setInferenceEventHash(DUMMY_INFERENCE_HASH)
                        .setReviewerId("reviewer-jane-doe")
                        .setAction(OversightAction.OVERRIDE)
                        .setOverrideDecision("APPROVED_BY_HUMAN")
                        .setRationale("Underwriting override: applicant has explained gap.")
                        .setReviewedHlc(DecoderTestSupport.FIXED_HLC)
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.HUMAN_OVERSIGHT, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.actor().type()).isEqualTo("human");
        assertThat(r.subject()).isEqualTo(Subject.UNKNOWN);
        assertThat(r.oversight()).isPresent();
        assertThat(r.oversight().get().action()).isEqualTo("override");
        assertThat(r.oversight().get().reviewerPseudonym()).isEqualTo("reviewer-jane-doe");
        assertThat(r.oversight().get().rationale())
                .isEqualTo("Underwriting override: applicant has explained gap.");
        assertThat(r.decision().selectedOption()).isEqualTo("APPROVED_BY_HUMAN");
    }

    @Test
    void auditor_mode_pseudonymizes_reviewer_id() {
        HumanOversightEvent payload =
                HumanOversightEvent.newBuilder()
                        .setInferenceEventHash(DUMMY_INFERENCE_HASH)
                        .setReviewerId("reviewer-12345")
                        .setAction(OversightAction.APPROVE)
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.HUMAN_OVERSIGHT, payload.toByteArray());
        DecoderTestSupport.RecordingPseudonymizer pseudo =
                new DecoderTestSupport.RecordingPseudonymizer();

        DecodedDecisionRecord r = decoder.decode(event, PrivacyMode.AUDITOR, pseudo).get(0);

        assertThat(pseudo.calls).containsExactly("reviewer:reviewer-12345");
        assertThat(r.oversight().get().reviewerPseudonym())
                .isEqualTo("audience-reviewer:reviewer-12345");
    }

    @Test
    void public_mode_redacts_rationale_and_override_decision() {
        HumanOversightEvent payload =
                HumanOversightEvent.newBuilder()
                        .setInferenceEventHash(DUMMY_INFERENCE_HASH)
                        .setReviewerId("r")
                        .setAction(OversightAction.OVERRIDE)
                        .setOverrideDecision("denied_due_to_X")
                        .setRationale("internal underwriting note that leaks business")
                        .build();
        CarveEvent event =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.HUMAN_OVERSIGHT, payload.toByteArray());

        DecodedDecisionRecord r =
                decoder.decode(event, PrivacyMode.PUBLIC, IdentityPseudonymizer.INSTANCE).get(0);

        assertThat(r.decision().selectedOption()).isEqualTo(PrivacyAnnotation.REDACTED_SENTINEL);
        assertThat(r.oversight().get().rationale()).isEqualTo(PrivacyAnnotation.REDACTED_SENTINEL);
        assertThat(r.annotation().redactedFields())
                .containsExactlyInAnyOrder("decision.selectedOption", "oversight.rationale");
    }

    @Test
    void each_oversight_action_maps_to_lowercase_consensus_string() {
        for (OversightAction in :
                new OversightAction[] {
                    OversightAction.APPROVE, OversightAction.OVERRIDE,
                    OversightAction.ESCALATE, OversightAction.DEFER
                }) {
            HumanOversightEvent p =
                    HumanOversightEvent.newBuilder()
                            .setInferenceEventHash(DUMMY_INFERENCE_HASH)
                            .setAction(in)
                            .build();
            CarveEvent e =
                    DecoderTestSupport.eventWithPayload(
                            LifecycleSchemaHashes.HUMAN_OVERSIGHT, p.toByteArray());
            DecodedDecisionRecord r =
                    decoder.decode(e, PrivacyMode.INTERNAL, IdentityPseudonymizer.INSTANCE).get(0);
            assertThat(r.oversight().get().action()).isEqualTo(in.name().toLowerCase());
        }
    }

    @Test
    void event_type_label_and_schema_hash_match_registry_contract() {
        assertThat(decoder.eventTypeLabel()).isEqualTo("ai.human_oversight");
        assertThat(decoder.schemaHash()).isEqualTo(LifecycleSchemaHashes.HUMAN_OVERSIGHT);
    }

    @Test
    void garbage_payload_without_inference_event_hash_routes_to_raw_fallback() {
        // Operator patch P1.B garbage test : oversight without inference_event_hash is
        // meaningless (the proto says it MUST reference the reviewed inference). Plausibility
        // routes such payloads to RawPayloadFallback with decodeQuality stamped.
        HumanOversightEvent emptyShell =
                HumanOversightEvent.newBuilder().setAction(OversightAction.APPROVE).build();
        CarveEvent garbage =
                DecoderTestSupport.eventWithPayload(
                        LifecycleSchemaHashes.HUMAN_OVERSIGHT, emptyShell.toByteArray());

        java.util.List<DecodedDecisionRecord> records =
                decoder.decode(garbage, PrivacyMode.AUDITOR, IdentityPseudonymizer.INSTANCE);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).decision().label()).isEqualTo("raw_payload");
        assertThat(records.get(0).annotation().decodeQuality())
                .contains(PrivacyAnnotation.DECODE_QUALITY_LIKELY_GARBAGE);
    }
}
