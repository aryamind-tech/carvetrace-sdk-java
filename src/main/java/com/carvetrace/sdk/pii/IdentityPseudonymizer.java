/*
 * Copyright (c) 2026 Aryamind SARL
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 */
package com.carvetrace.sdk.pii;

import java.util.Objects;
import java.util.Optional;

/**
 * Pass-through {@link Pseudonymizer} for INTERNAL-audience report decoders. Returns the input value
 * unchanged ; needs no key material.
 *
 * <p>Rationale (CARVETRACE.V04.RICH_REPORTS RECON Q1 / operator decision) : in the rich-reports
 * {@code INTERNAL} privacy mode the audience is the customer's own staff, who already hold the
 * producer-side HMAC mapping. Re-pseudonymizing would just obscure their own data. The {@link
 * IdentityPseudonymizer} preserves the on-chain pseudonym verbatim so internal lookup tables work.
 *
 * <p>For {@code AUDITOR} / {@code REGULATOR} / {@code PUBLIC} privacy modes, callers wire a real
 * {@link HmacPseudonymizer} instantiated with an audience-scoped key.
 *
 * <p>Located alongside {@link HmacPseudonymizer} (rather than in {@code
 * com.carvetrace.sdk.report.decoder}) per operator decision P1.A — implementations of {@link
 * Pseudonymizer} belong in the {@code pii} package regardless of which subsystem consumes them.
 */
public final class IdentityPseudonymizer implements Pseudonymizer {

    /** Stable singleton — the identity transform has no state. */
    public static final IdentityPseudonymizer INSTANCE = new IdentityPseudonymizer();

    /** Reserved key identifier surfaced via {@link #keyId()} so audits can detect identity use. */
    public static final String KEY_ID = "identity";

    private IdentityPseudonymizer() {}

    @Override
    public String pseudonymize(String category, String plaintext) {
        return Objects.requireNonNull(plaintext, "plaintext");
    }

    @Override
    public Optional<String> reidentify(String pseudonym, String category) {
        // Identity transform — the "pseudonym" IS the plaintext.
        return Optional.ofNullable(pseudonym);
    }

    @Override
    public String keyId() {
        return KEY_ID;
    }
}
