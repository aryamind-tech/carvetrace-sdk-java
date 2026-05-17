/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.operator;

import com.carvetrace.protocol.ai.proto.OperatorIdentity;
import com.carvetrace.protocol.ai.proto.OperatorType;
import com.google.protobuf.ByteString;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Fluent builder for {@link OperatorIdentity} that pseudonymizes the legal identifier (e.g. SSO
 * subject ID) before it lands in the proto. Defensive against leaking raw names into the chain.
 *
 * <p>Privacy-by-design : {@link #identifier(String)} accepts a clear-text identifier (operator
 * supplies SSO sub, email, employee ID) ; the builder runs it through HMAC-SHA-256 with the
 * configured salt before storing in {@code operator_pseudonym}. The salt is operator-controlled —
 * the chain stores the pseudonym, the operator's IAM keeps the mapping.
 */
public final class OperatorIdentityBuilder {

    private final byte[] salt;
    private OperatorType type = OperatorType.OPERATOR_TYPE_UNSPECIFIED;
    private String pseudonym = "";
    private String orgId = "";
    private String department = "";
    private String role = "";
    private String authMethod = "";
    private String authSessionId = "";
    private byte[] signature = new byte[0];
    private byte[] keyFingerprint = new byte[0];

    public OperatorIdentityBuilder(byte[] salt) {
        if (salt == null || salt.length < 16) {
            throw new IllegalArgumentException(
                    "pseudonym salt must be at least 16 bytes (got "
                            + (salt == null ? 0 : salt.length)
                            + ")");
        }
        this.salt = salt.clone();
    }

    public OperatorIdentityBuilder type(OperatorType t) {
        this.type = t;
        return this;
    }

    /** Pseudonymize a clear-text identifier (SSO sub, email, employee ID). */
    public OperatorIdentityBuilder identifier(String clearTextIdentifier) {
        if (clearTextIdentifier == null || clearTextIdentifier.isBlank()) {
            throw new IllegalArgumentException("identifier must not be empty");
        }
        this.pseudonym = hmacHex(clearTextIdentifier);
        return this;
    }

    /** Use an already-pseudonymized value (must be 64-char lowercase hex). */
    public OperatorIdentityBuilder pseudonymHex(String hex) {
        if (hex == null || !hex.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException(
                    "pseudonym must be 64-char lower hex (got: "
                            + (hex == null ? "null" : hex.length() + " chars")
                            + ")");
        }
        this.pseudonym = hex;
        return this;
    }

    public OperatorIdentityBuilder orgId(String s) {
        this.orgId = s == null ? "" : s;
        return this;
    }

    public OperatorIdentityBuilder department(String s) {
        this.department = s == null ? "" : s;
        return this;
    }

    public OperatorIdentityBuilder role(String s) {
        this.role = s == null ? "" : s;
        return this;
    }

    public OperatorIdentityBuilder authMethod(String s) {
        this.authMethod = s == null ? "" : s;
        return this;
    }

    public OperatorIdentityBuilder authSessionId(String s) {
        this.authSessionId = s == null ? "" : s;
        return this;
    }

    public OperatorIdentityBuilder signature(byte[] sig) {
        this.signature = sig == null ? new byte[0] : sig.clone();
        return this;
    }

    public OperatorIdentityBuilder keyFingerprint(byte[] fp) {
        if (fp != null && fp.length != 0 && fp.length != 32) {
            throw new IllegalArgumentException(
                    "operator_key_fingerprint must be empty or 32 bytes (got " + fp.length + ")");
        }
        this.keyFingerprint = fp == null ? new byte[0] : fp.clone();
        return this;
    }

    public OperatorIdentity build() {
        return OperatorIdentity.newBuilder()
                .setType(type)
                .setOperatorPseudonym(pseudonym)
                .setOperatorOrgId(orgId)
                .setOperatorDepartment(department)
                .setOperatorRole(role)
                .setAuthMethod(authMethod)
                .setAuthSessionId(authSessionId)
                .setOperatorSignature(ByteString.copyFrom(signature))
                .setOperatorKeyFingerprint(ByteString.copyFrom(keyFingerprint))
                .build();
    }

    private String hmacHex(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(salt, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("HmacSHA256 unavailable", ex);
        }
    }
}
