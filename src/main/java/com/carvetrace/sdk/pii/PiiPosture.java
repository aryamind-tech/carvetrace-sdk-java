/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of CarveTrace commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE file). Commercial license terms apply.
 */
package com.carvetrace.sdk.pii;

import java.util.Objects;

/**
 * The PII handling stance declared by an application on its producer. Exactly one of the variants
 * must be selected before a payload whose proto descriptor is listed in {@link
 * com.carvetrace.protocol.pii.PiiFieldRegistry} can be written ; otherwise the producer fails loud
 * with {@link PiiUnacknowledgedException}.
 *
 * <p>This is the B-fail-loud guardrail (positioning decision 2026-05-23). The SDK does NOT supply a
 * Pseudonymizer or any key material ; it merely refuses to let a negligent caller silently write
 * clear-text PII into the immutable chain. Choose between :
 *
 * <ul>
 *   <li>{@link Pseudonymizing}, providing a {@link Pseudonymizer} that the SDK applies to PII
 *       fields before serialization — the chain stores pseudonyms.
 *   <li>{@link SelfManaged}, declaring that the application pre-pseudonymizes upstream of the
 *       producer — the SDK passes payloads through verbatim. Use only when the caller has
 *       confidence in upstream sanitization.
 * </ul>
 */
public sealed interface PiiPosture permits PiiPosture.Pseudonymizing, PiiPosture.SelfManaged {

    /** Variant : the SDK applies the wrapped {@link Pseudonymizer} to PII fields before write. */
    record Pseudonymizing(Pseudonymizer pseudonymizer) implements PiiPosture {
        public Pseudonymizing {
            Objects.requireNonNull(pseudonymizer, "pseudonymizer");
        }
    }

    /** Variant : the application has pseudonymized upstream ; SDK writes payloads verbatim. */
    record SelfManaged() implements PiiPosture {
        public static final SelfManaged INSTANCE = new SelfManaged();
    }
}
