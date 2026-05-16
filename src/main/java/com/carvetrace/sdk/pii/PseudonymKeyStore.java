/*
 * Copyright (c) 2026 Aryamind SARL
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.carvetrace.sdk.pii;

import java.util.Optional;
import java.util.Set;

/**
 * Provides keyed material to {@link Pseudonymizer} implementations. The key store is the security
 * boundary for re-identification: a deployer holding the key store can recover original values from
 * re-identifiable pseudonyms (FF1 format-preserving), while a third party with only the chain
 * cannot.
 *
 * <p>This SPI is the integration point for production key managers. Reference implementations cover
 * dev/test scenarios; production deployments are expected to replace them with deployer- controlled
 * implementations.
 *
 * <h2>Reference implementations</h2>
 *
 * <ul>
 *   <li>{@code JcaPseudonymKeyStore} — backed by a Java KeyStore file. Suitable for single-host
 *       deployments and integration tests. Default in v0.
 *   <li>{@code EnvPseudonymKeyStore} — reads keys from environment variables (base64-encoded). Dev
 *       / test only — do NOT use in production.
 * </ul>
 *
 * <h2>Extension points (deferred to v0.2)</h2>
 *
 * <ul>
 *   <li>{@code VaultPseudonymKeyStore} — HashiCorp Vault transit-secrets backend. Stub interface
 *       only in v0; full implementation in v0.2.
 *   <li>{@code KmsPseudonymKeyStore} — AWS KMS asymmetric / symmetric key wrapping. Stub interface
 *       only in v0; full implementation in v0.2.
 * </ul>
 *
 * <h2>Key rotation</h2>
 *
 * <p>Operators rotate keys by writing a new key under a new {@code keyId} and updating the
 * application's {@link Pseudonymizer} configuration to use it. Pre-rotation pseudonyms remain
 * recoverable by the old key (kept indefinitely in the keystore) but new pseudonyms use the new
 * key. The chain SHOULD record the rotation as a domain event so auditors can interpret which
 * pseudonyms map to which keyspace.
 *
 * @since 0.2.0 (REPACKAGING.FULL step 26)
 */
public interface PseudonymKeyStore {

    /**
     * Look up the active key bytes for the given {@code keyId}. Returns empty when no key is
     * registered under that id (the {@link Pseudonymizer} should fail produce-time rather than
     * silently dropping pseudonymization).
     */
    Optional<byte[]> lookup(String keyId);

    /** All key ids known to this store. Used by operators to audit which keys are loaded. */
    Set<String> keyIds();

    /** Identifier of the currently-active key — the one new pseudonyms should use. */
    String activeKeyId();
}
