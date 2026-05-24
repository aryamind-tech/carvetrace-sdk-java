/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of CarveTrace commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE file). Commercial license terms apply.
 */
package com.carvetrace.sdk.pii.runtime;

import com.carvetrace.protocol.pii.PiiFieldRegistry;
import com.carvetrace.sdk.pii.Pseudonymizer;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Message;
import java.util.Objects;
import java.util.Set;

/**
 * Runtime walker for protobuf {@link Message} payloads. Replaces the values of fields named in the
 * {@link PiiFieldRegistry} with the pseudonyms returned by the configured {@link Pseudonymizer},
 * then returns the rebuilt message.
 *
 * <p>This is the proto-aware sibling of {@link PiiWalker} (which walks {@code @PII}-annotated POJO
 * fields). Proto-generated classes do not carry the {@code @PII} annotation — the registry lookup
 * by descriptor full-name replaces the annotation as the source of truth, and the writer side
 * mutates a {@link Message.Builder} rather than a Java field via reflection.
 *
 * <p>Scope : v0 covers string scalars only (the dominant PII shape in AiInferenceEvent /
 * HumanOversightEvent). Repeated string and nested-message PII are deferred to a follow-up if and
 * when a payload schema declares one.
 */
public final class ProtoPiiWalker {

    private ProtoPiiWalker() {}

    /**
     * Apply {@code pseudonymizer} to every field of {@code message} whose name appears in {@code
     * piiFieldNames}. The original message is not mutated ; a new builder-rebuilt message is
     * returned. Fields not in the set are passed through verbatim.
     *
     * <p>If {@code piiFieldNames} is empty (the message has no registered PII), the original
     * message is returned unchanged.
     *
     * @throws IllegalArgumentException if {@code piiFieldNames} contains a name that does not exist
     *     on the message's descriptor — that indicates a registry/proto drift the drift guard test
     *     should have caught.
     */
    public static Message apply(
            Message message, Pseudonymizer pseudonymizer, Set<String> piiFieldNames) {
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(pseudonymizer, "pseudonymizer");
        Objects.requireNonNull(piiFieldNames, "piiFieldNames");
        if (piiFieldNames.isEmpty()) {
            return message;
        }
        Message.Builder builder = message.toBuilder();
        for (String fieldName : piiFieldNames) {
            FieldDescriptor fd = message.getDescriptorForType().findFieldByName(fieldName);
            if (fd == null) {
                throw new IllegalArgumentException(
                        "PII registry lists '"
                                + fieldName
                                + "' on "
                                + message.getDescriptorForType().getFullName()
                                + " but the proto descriptor has no such field — registry drift");
            }
            // v0 scope : string scalars only.
            if (fd.isRepeated() || fd.getJavaType() != FieldDescriptor.JavaType.STRING) {
                continue;
            }
            String plaintext = (String) message.getField(fd);
            if (plaintext == null || plaintext.isEmpty()) {
                // Leave empty / unset fields untouched — pseudonymizing "" yields a deterministic
                // but useless string. The empty value carries no PII either way.
                continue;
            }
            String pseudonym = pseudonymizer.pseudonymize(fd.getName(), plaintext);
            builder.setField(fd, pseudonym);
        }
        return builder.build();
    }
}
