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

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field on a payload class as personal data (PII / personally identifiable information).
 * The Carvetrace SDK applies the application-configured {@link Pseudonymizer} to such fields
 * automatically at produce-time. Maps to RGPD Article 32 ("security of processing") and EU AI Act
 * Article 12.2(c) (pseudonymization).
 *
 * <p>Pseudonymization is OPT-IN per field — the application chooses which fields are personal. The
 * framework does not auto-detect.
 *
 * <h2>Behavioural contract</h2>
 *
 * <ul>
 *   <li>At produce-time, before the canonical preimage is computed, the SDK walks the payload
 *       object reflectively (or applies a generated codec for compiled-payload paths) and calls
 *       {@link Pseudonymizer#pseudonymize(String, String)} on every {@code String} value found at a
 *       {@code @PII}-annotated field.
 *   <li>The returned pseudonym replaces the original value in the in-flight payload BEFORE
 *       serialization to bytes. The chain therefore stores ONLY the pseudonym; the original PII
 *       never lands on the chain.
 *   <li>Non-{@code String} types annotated {@code @PII} (e.g. {@code byte[]}, numeric IDs) are
 *       converted to their UTF-8 / decimal representation, pseudonymized, then put back. The
 *       round-trip is implementation-defined per {@link Pseudonymizer}.
 *   <li>Re-identification (recovering the original from the pseudonym) requires access to the
 *       {@link PseudonymKeyStore}. Without it, the chain is irreversible for the affected fields —
 *       which is the security property RGPD Article 32 calls for.
 * </ul>
 *
 * <h2>Key management responsibility</h2>
 *
 * <p>The application owns the pseudonymization key lifecycle. The reference {@link
 * PseudonymKeyStore} implementations support development (env vars), testing (JCA keystore), and
 * placeholder extension points for HashiCorp Vault and AWS KMS (deferred to v0.2).
 *
 * <h2>Pseudonymization vs encryption</h2>
 *
 * <p>Pseudonymization is deterministic by default (HMAC-SHA256 with a key) so that joins, equality
 * checks, and de-duplication continue to work on the pseudonymized values. The tradeoff: if the
 * keyspace is small (e.g. 9-digit national IDs), the pseudonyms are subject to brute-force
 * pre-image attacks if the key leaks. For high-cardinality identifiers (email addresses, UUIDs)
 * deterministic pseudonymization is adequate; for low-cardinality identifiers consider format-
 * preserving variants or encryption-at-rest in addition.
 *
 * @since 0.2.0 (REPACKAGING.FULL step 26)
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
public @interface PII {

    /**
     * Optional categorization tag — "name", "email", "national_id", "address", etc. The framework
     * does not interpret the value; it is passed through to {@link
     * Pseudonymizer#pseudonymize(String, String)} as the {@code category} argument so that
     * implementations can select per-category strategies (e.g. format-preserving for emails,
     * deterministic HMAC for opaque IDs).
     */
    String value() default "";
}
