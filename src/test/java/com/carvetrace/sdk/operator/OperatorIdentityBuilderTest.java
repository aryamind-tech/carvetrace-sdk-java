/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.operator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.carvetrace.protocol.ai.proto.OperatorIdentity;
import com.carvetrace.protocol.ai.proto.OperatorType;
import org.junit.jupiter.api.Test;

class OperatorIdentityBuilderTest {

    private static final byte[] SALT = new byte[32];

    static {
        for (int i = 0; i < 32; i++) SALT[i] = (byte) i;
    }

    @Test
    void identifier_is_pseudonymized() {
        OperatorIdentity op =
                new OperatorIdentityBuilder(SALT)
                        .type(OperatorType.OPERATOR_TYPE_HUMAN_INDIVIDUAL)
                        .identifier("alice@example.com")
                        .role("DPO")
                        .build();
        assertEquals(64, op.getOperatorPseudonym().length());
        assertTrue(op.getOperatorPseudonym().matches("[0-9a-f]{64}"));
        assertNotEquals("alice@example.com", op.getOperatorPseudonym());
    }

    @Test
    void same_identifier_same_salt_yields_same_pseudonym() {
        OperatorIdentity a = new OperatorIdentityBuilder(SALT).identifier("subj-1").build();
        OperatorIdentity b = new OperatorIdentityBuilder(SALT).identifier("subj-1").build();
        assertEquals(a.getOperatorPseudonym(), b.getOperatorPseudonym());
    }

    @Test
    void empty_identifier_rejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new OperatorIdentityBuilder(SALT).identifier(""));
    }

    @Test
    void short_salt_rejected() {
        assertThrows(
                IllegalArgumentException.class, () -> new OperatorIdentityBuilder(new byte[4]));
    }

    @Test
    void pseudonym_hex_passthrough_validated() {
        String hex = "a".repeat(64);
        OperatorIdentity op = new OperatorIdentityBuilder(SALT).pseudonymHex(hex).build();
        assertEquals(hex, op.getOperatorPseudonym());

        assertThrows(
                IllegalArgumentException.class,
                () -> new OperatorIdentityBuilder(SALT).pseudonymHex("ZZ"));
    }

    @Test
    void key_fingerprint_length_validated() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new OperatorIdentityBuilder(SALT).keyFingerprint(new byte[16]));
        OperatorIdentity op =
                new OperatorIdentityBuilder(SALT).keyFingerprint(new byte[32]).build();
        assertEquals(32, op.getOperatorKeyFingerprint().size());
    }

    @Test
    void auto_resolver_none_returns_empty() {
        assertTrue(OperatorAutoResolver.none().resolveCurrent().isEmpty());
    }
}
