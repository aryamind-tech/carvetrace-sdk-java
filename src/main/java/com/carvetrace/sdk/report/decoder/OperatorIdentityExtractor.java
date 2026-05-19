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

import com.carvetrace.protocol.ai.proto.OperatorIdentity;
import com.carvetrace.protocol.ai.proto.OperatorType;
import com.carvetrace.sdk.pii.Pseudonymizer;

/**
 * Utility class that converts a nested {@link OperatorIdentity} proto into an {@link Actor} record.
 * Called from the parent decoders that carry an operator field ({@code AiSessionStartedDecoder},
 * {@code BiometricMatchEventDecoder}, etc.).
 *
 * <p>Per RECON Q4 / operator decision : {@code OperatorIdentity} is NOT a top-level decoder — it's
 * a nested message used as a sub-field on other events. There is no top-level {@code
 * OperatorIdentityEvent} payload in the protocol. This utility is the integration seam ; exercise
 * it via the parent decoders' tests rather than via a dedicated test class.
 */
public final class OperatorIdentityExtractor {

    /** Pseudonymizer category tag for operator identifiers. */
    static final String OPERATOR_CATEGORY = "operator";

    private OperatorIdentityExtractor() {}

    /**
     * Convert an {@link OperatorIdentity} proto to an {@link Actor} record, applying the
     * audience-scoped pseudonymizer to the operator's identifier.
     *
     * @param identity the operator-identity proto (may be a default/empty instance — in that case
     *     returns {@link Actor#UNKNOWN}).
     * @param pseudonymizer audience-scoped pseudonymizer ({@link IdentityPseudonymizer} for {@link
     *     PrivacyMode#INTERNAL}).
     * @return the actor record. The {@code version} field is always empty — operator identity has
     *     no version concept.
     */
    public static Actor toActor(OperatorIdentity identity, Pseudonymizer pseudonymizer) {
        if (identity == null
                || (identity.getOperatorPseudonym().isEmpty()
                        && identity.getType() == OperatorType.OPERATOR_TYPE_UNSPECIFIED)) {
            return Actor.UNKNOWN;
        }
        String type = mapType(identity.getType());
        String id =
                identity.getOperatorPseudonym().isEmpty()
                        ? ""
                        : pseudonymizer.pseudonymize(
                                OPERATOR_CATEGORY, identity.getOperatorPseudonym());
        // Version concept not applicable to operators — kept empty so the Actor shape stays
        // consistent with the AI-system case where version is the model version.
        return new Actor(type, id, "");
    }

    private static String mapType(OperatorType type) {
        if (type == null) {
            return "unknown";
        }
        return switch (type) {
            case OPERATOR_TYPE_HUMAN_INDIVIDUAL -> "human";
            case OPERATOR_TYPE_DEPARTMENT -> "human_team";
            case OPERATOR_TYPE_AUTOMATED_SYSTEM -> "ai_system";
            case OPERATOR_TYPE_EXTERNAL_AUDITOR -> "external_human";
            case OPERATOR_TYPE_UNSPECIFIED, UNRECOGNIZED -> "unknown";
        };
    }
}
