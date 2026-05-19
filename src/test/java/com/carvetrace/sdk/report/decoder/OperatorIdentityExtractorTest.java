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

import com.carvetrace.protocol.ai.proto.OperatorIdentity;
import com.carvetrace.protocol.ai.proto.OperatorType;
import com.carvetrace.sdk.pii.IdentityPseudonymizer;
import org.junit.jupiter.api.Test;

/**
 * Per RECON Q4, OperatorIdentityExtractor is exercised primarily via its parent decoders. These
 * direct tests pin the type-mapping contract so future enum changes can't silently drift.
 */
class OperatorIdentityExtractorTest {

    @Test
    void human_individual_maps_to_human_actor() {
        OperatorIdentity id =
                OperatorIdentity.newBuilder()
                        .setType(OperatorType.OPERATOR_TYPE_HUMAN_INDIVIDUAL)
                        .setOperatorPseudonym("op-xyz")
                        .build();
        Actor a = OperatorIdentityExtractor.toActor(id, IdentityPseudonymizer.INSTANCE);
        assertThat(a.type()).isEqualTo("human");
        assertThat(a.id()).isEqualTo("op-xyz");
        assertThat(a.version()).isEmpty();
    }

    @Test
    void each_operator_type_maps_to_consensus_string() {
        assertThat(
                        OperatorIdentityExtractor.toActor(
                                        buildWith(OperatorType.OPERATOR_TYPE_DEPARTMENT, "x"),
                                        IdentityPseudonymizer.INSTANCE)
                                .type())
                .isEqualTo("human_team");
        assertThat(
                        OperatorIdentityExtractor.toActor(
                                        buildWith(OperatorType.OPERATOR_TYPE_AUTOMATED_SYSTEM, "x"),
                                        IdentityPseudonymizer.INSTANCE)
                                .type())
                .isEqualTo("ai_system");
        assertThat(
                        OperatorIdentityExtractor.toActor(
                                        buildWith(OperatorType.OPERATOR_TYPE_EXTERNAL_AUDITOR, "x"),
                                        IdentityPseudonymizer.INSTANCE)
                                .type())
                .isEqualTo("external_human");
    }

    @Test
    void unspecified_or_empty_identity_returns_unknown_actor() {
        assertThat(OperatorIdentityExtractor.toActor(null, IdentityPseudonymizer.INSTANCE))
                .isEqualTo(Actor.UNKNOWN);
        assertThat(
                        OperatorIdentityExtractor.toActor(
                                OperatorIdentity.getDefaultInstance(),
                                IdentityPseudonymizer.INSTANCE))
                .isEqualTo(Actor.UNKNOWN);
    }

    @Test
    void operator_pseudonym_is_re_pseudonymized_via_injected_pseudonymizer() {
        OperatorIdentity id =
                OperatorIdentity.newBuilder()
                        .setType(OperatorType.OPERATOR_TYPE_HUMAN_INDIVIDUAL)
                        .setOperatorPseudonym("ops-alice")
                        .build();
        DecoderTestSupport.RecordingPseudonymizer pseudo =
                new DecoderTestSupport.RecordingPseudonymizer();
        Actor a = OperatorIdentityExtractor.toActor(id, pseudo);
        assertThat(pseudo.calls).containsExactly("operator:ops-alice");
        assertThat(a.id()).isEqualTo("audience-operator:ops-alice");
    }

    private static OperatorIdentity buildWith(OperatorType t, String pseudo) {
        return OperatorIdentity.newBuilder().setType(t).setOperatorPseudonym(pseudo).build();
    }
}
