/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.key;

import java.security.PrivateKey;
import java.security.PublicKey;

/**
 * Abstracts the storage backend of a producer's ECDSA P-256 signing key. Callers obtain a {@link
 * PrivateKey} handle whose underlying material may live in a PEM file on disk, in a PKCS#11 token
 * (HSM, cloud HSM, SoftHSM2), or in any other future backend, without needing to know which.
 *
 * <p>The wire output is identical across backends — {@code SHA256withECDSA} over the canonical
 * event preimage produces DER-encoded ECDSA bytes per RFC 5480 regardless of where the private
 * scalar lives. See {@code com.carvetrace.sdk.EventSigner} and {@code
 * com.carvetrace.sdk.pkcs11.Pkcs11EventSigner} doc-comments — the backend is a key-storage choice,
 * not a wire-format choice. Verifiers (Java, Python, Rust, WASM) accept signatures from any backend
 * with no provider-specific code.
 *
 * <p><b>Lifecycle</b> : implementations may hold transient resources (PKCS#11 sessions, JCA
 * providers). Callers should {@link #close()} when done. Implementations whose backend has no
 * resources (e.g. in-memory PEM-loaded keys) provide a no-op close.
 *
 * <p><b>Provenance reporting</b> : {@link #backend()} returns a short label ("pem", "pkcs11") and
 * {@link #isHardwareBacked()} flags hardware-backed keys for compliance audits / dashboard surfaces
 * that want to surface "producer key lives in HSM" without exposing implementation details.
 */
public interface SigningKeyProvider extends AutoCloseable {

    /** The producer's ECDSA P-256 private key handle. Never null. */
    PrivateKey privateKey();

    /**
     * The matching ECDSA P-256 public key — used by callers to compute the producer key fingerprint
     * (SHA-256 of SPKI-DER) recorded on every signed event. Never null.
     */
    PublicKey publicKey();

    /** Short label identifying the backend : {@code "pem"} or {@code "pkcs11"}. */
    String backend();

    /**
     * {@code true} when the private scalar lives in tamper-resistant hardware (TPM, HSM, cloud
     * HSM). PKCS#11-backed providers return true ; PEM-file providers return false. Used by
     * compliance surfaces that want to declare "signing key hardware-backed" without leaking the
     * specific backend choice.
     */
    boolean isHardwareBacked();

    /** No-op default ; implementations may override to release sessions / providers. */
    @Override
    default void close() {}
}
