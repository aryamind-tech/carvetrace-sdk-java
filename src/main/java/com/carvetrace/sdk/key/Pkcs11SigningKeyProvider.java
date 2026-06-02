/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.key;

import com.carvetrace.sdk.pkcs11.Pkcs11Config;
import com.carvetrace.sdk.pkcs11.Pkcs11EventSigner;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Objects;

/**
 * {@link SigningKeyProvider} backed by a PKCS#11 token (HSM, cloud HSM, SoftHSM2 in development).
 * Wraps the existing {@link Pkcs11EventSigner}, exposing its {@link PrivateKey} + {@link PublicKey}
 * via the unified provider interface. Wire output is identical to the PEM-backed provider — both
 * route through the same {@code SHA256withECDSA} JCA path.
 *
 * <p>The PIN {@code char[]} is consumed during construction inside {@link
 * Pkcs11EventSigner#forSlot} and is NOT retained on this object. Callers should zeroise their copy
 * after instantiation.
 */
public final class Pkcs11SigningKeyProvider implements SigningKeyProvider {

    private final Pkcs11EventSigner signer;

    private Pkcs11SigningKeyProvider(Pkcs11EventSigner signer) {
        this.signer = Objects.requireNonNull(signer, "signer");
    }

    /**
     * Open a PKCS#11 session and resolve the signing key handle. Caller MUST zeroise {@code pin}
     * after the call returns.
     */
    public static Pkcs11SigningKeyProvider open(Pkcs11Config config, char[] pin) {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(pin, "pin");
        Pkcs11EventSigner signer =
                Pkcs11EventSigner.forSlot(
                        config.libraryPath(), config.slotId(), pin, config.keyAlias());
        return new Pkcs11SigningKeyProvider(signer);
    }

    @Override
    public PrivateKey privateKey() {
        return signer.privateKey();
    }

    @Override
    public PublicKey publicKey() {
        return signer.publicKey();
    }

    @Override
    public String backend() {
        return "pkcs11";
    }

    @Override
    public boolean isHardwareBacked() {
        return true;
    }
}
