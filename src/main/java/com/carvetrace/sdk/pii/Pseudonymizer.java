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

/**
 * Transforms personal data values into stable, application-defined pseudonyms before they reach the
 * chain. Used by the SDK at produce-time on every field annotated {@link PII}.
 *
 * <p>The contract:
 *
 * <ul>
 *   <li>{@link #pseudonymize(String, String)} is deterministic — calling it twice with the same
 *       inputs returns the same pseudonym. This preserves equality joins on pseudonymized values.
 *   <li>{@link #reidentify(String, String)} returns the original value when the implementation
 *       supports re-identification AND the caller has key access. Implementations MAY return {@link
 *       Optional#empty()} to indicate "irreversibly pseudonymized" — for example, an HMAC
 *       implementation cannot recover the input even with the key.
 *   <li>{@link #keyId()} returns the identifier of the key currently in use. Pseudonyms produced
 *       under different keys are NOT comparable; rotating the key produces a new pseudonym
 *       namespace. Operators should record key-rotation events on the chain so auditors can
 *       reconstruct which pseudonym maps to which keyspace.
 * </ul>
 *
 * <h2>Reference implementations</h2>
 *
 * <ul>
 *   <li>{@code HmacPseudonymizer} — deterministic, uses HMAC-SHA256 with a per-key secret. Output
 *       is hex-encoded SHA-256 digest. NOT re-identifiable. Default for most use cases.
 *   <li>{@code FormatPreservingPseudonymizer} — FF1 format-preserving encryption, preserves the
 *       structure of the input (email-shaped → email-shaped, phone-shaped → phone-shaped). IS
 *       re-identifiable when the caller has the key. Use when downstream systems require structural
 *       validity.
 * </ul>
 *
 * <p>Both reference implementations and the {@link PseudonymKeyStore} they consume are reference
 * APIs intended to be replaced by deployer-supplied implementations in production. The SDK does not
 * bundle a default key.
 *
 * @since 0.2.0 (REPACKAGING.FULL step 26)
 */
public interface Pseudonymizer {

    /**
     * Replace a personal-data value with a stable pseudonym.
     *
     * @param category the optional category tag from {@link PII#value()} — implementations may use
     *     it to select a per-category strategy. Empty string when the annotation has no value.
     * @param plaintext the original PII value as a {@code String}. The SDK converts non-String
     *     fields to their UTF-8 / decimal representation before calling this method; see {@link
     *     PII} for the round-trip contract.
     * @return the pseudonym to be written to the chain. MUST be deterministic for the same ({@code
     *     category}, {@code plaintext}) inputs under the same {@link #keyId()}.
     */
    String pseudonymize(String category, String plaintext);

    /**
     * Recover the original value from a pseudonym, when the implementation supports it AND the
     * caller has access to the key.
     *
     * @param pseudonym the value previously returned by {@link #pseudonymize(String, String)}.
     * @param category the category tag used at pseudonymization time.
     * @return the original plaintext, or {@link Optional#empty()} if this implementation is
     *     irreversible (e.g. HMAC) or the key is unavailable.
     */
    Optional<String> reidentify(String pseudonym, String category);

    /**
     * Identifier of the key currently in use. Pseudonyms produced under one key are NOT comparable
     * to pseudonyms produced under another key.
     */
    String keyId();
}
