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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.carvetrace.sdk.pii.IdentityPseudonymizer;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Foundation-level tests : enum coverage, annotation immutability, IdentityPseudonymizer
 * pass-through. Decoder integration is covered by per-decoder test classes.
 */
class PrivacyModeAndAnnotationTest {

    @Test
    void privacy_mode_carries_exactly_four_values() {
        assertThat(PrivacyMode.values())
                .containsExactly(
                        PrivacyMode.INTERNAL,
                        PrivacyMode.AUDITOR,
                        PrivacyMode.REGULATOR,
                        PrivacyMode.PUBLIC);
    }

    @Test
    void privacy_annotation_rejects_null_mode() {
        assertThatThrownBy(() -> new PrivacyAnnotation(null, List.of(), "k"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void privacy_annotation_normalises_null_lists_and_key() {
        PrivacyAnnotation a = new PrivacyAnnotation(PrivacyMode.AUDITOR, null, null);
        assertThat(a.redactedFields()).isEmpty();
        assertThat(a.pseudonymizerKeyId()).isEmpty();
    }

    @Test
    void redacted_sentinel_is_stable_string() {
        // Pinned as a public constant so renderers can match on it.
        assertThat(PrivacyAnnotation.REDACTED_SENTINEL).isEqualTo("[REDACTED: public mode]");
    }

    @Test
    void identity_pseudonymizer_returns_plaintext_unchanged() {
        IdentityPseudonymizer id = IdentityPseudonymizer.INSTANCE;
        assertThat(id.pseudonymize("subject", "alice-123")).isEqualTo("alice-123");
        assertThat(id.pseudonymize("operator", "ops-team-7")).isEqualTo("ops-team-7");
        assertThat(id.keyId()).isEqualTo("identity");
    }

    @Test
    void identity_pseudonymizer_reidentify_returns_input() {
        // Identity transform: pseudonym IS the plaintext, so reidentify returns it.
        assertThat(IdentityPseudonymizer.INSTANCE.reidentify("alice-123", "subject"))
                .contains("alice-123");
    }
}
