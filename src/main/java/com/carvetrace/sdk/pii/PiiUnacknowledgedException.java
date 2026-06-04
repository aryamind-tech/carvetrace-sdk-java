/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of CarveTrace commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE file). Commercial license terms apply.
 */
package com.carvetrace.sdk.pii;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Thrown when the application attempts to write a payload whose proto descriptor declares PII
 * fields (per {@link com.carvetrace.protocol.pii.PiiFieldRegistry}) without first selecting a
 * {@link PiiPosture} on its producer.
 *
 * <p>Resolution : call either {@code producer.pseudonymizer(p)} or {@code
 * producer.acknowledgePiiSelfManaged()} before {@code .write().payload(typedMessage).send()}.
 */
public final class PiiUnacknowledgedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String messageFullName;
    private final Set<String> piiFields;

    public PiiUnacknowledgedException(String messageFullName, Set<String> piiFields) {
        super(buildMessage(messageFullName, piiFields));
        this.messageFullName = messageFullName;
        this.piiFields = Collections.unmodifiableSet(new LinkedHashSet<>(piiFields));
    }

    public String messageFullName() {
        return messageFullName;
    }

    public Set<String> piiFields() {
        return piiFields;
    }

    private static String buildMessage(String messageFullName, Set<String> piiFields) {
        return "Payload "
                + messageFullName
                + " carries PII-marked field(s) "
                + piiFields
                + " but the producer has no PII posture configured. The chain is immutable —"
                + " clear-text PII written here cannot be deleted. Configure the producer with"
                + " either .pseudonymizer(myPseudonymizer) (SDK auto-pseudonymizes the fields"
                + " before serialization) or .acknowledgePiiSelfManaged() (you have"
                + " pseudonymized upstream and accept responsibility).";
    }

    /**
     * CARVETRACE.FORGEABILITY Phase N3 (2026-06-04) — refuse {@code payload(byte[])} writes when
     * the producer has no PII posture. byte[] is opaque-to-SDK by definition ; the SDK cannot
     * inspect the type or check the registry. The caller MUST explicitly accept responsibility for
     * PII via {@link com.carvetrace.sdk.pii.PiiPosture.SelfManaged} (typically by calling {@code
     * producer.acknowledgePiiSelfManaged()}).
     *
     * <p>{@link com.carvetrace.sdk.pii.PiiPosture.Pseudonymizing} is NOT allowed with byte[]
     * because the SDK has no descriptor to walk — the typed {@code payload(Message)} overload is
     * the only path that supports auto-pseudonymization.
     */
    public static PiiUnacknowledgedException forOpaqueBytes(String reason) {
        return new PiiUnacknowledgedException(reason);
    }

    private PiiUnacknowledgedException(String reason) {
        super(reason);
        this.messageFullName = "(opaque byte[] payload)";
        this.piiFields = Set.of();
    }
}
