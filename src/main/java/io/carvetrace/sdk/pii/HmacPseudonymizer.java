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
package io.carvetrace.sdk.pii;

import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Reference {@link Pseudonymizer} that emits HMAC-SHA256 of the plaintext as a hex-encoded string.
 * Deterministic, irreversible, no special structure preserved.
 *
 * <p>Use cases: opaque identifiers (UUIDs, internal user ids, hashed national-id digests) where
 * downstream systems do not require structural validity. Equality and hash-join semantics are
 * preserved across the pseudonymization boundary because the HMAC is deterministic for a fixed
 * key.
 *
 * <p>Security properties: the pseudonym is irreversible without the HMAC key (and remains
 * irreversible WITH the key — this is the SHA-256 one-way property). For high-cardinality inputs
 * (UUIDs, email addresses) brute-force pre-image search is computationally infeasible. For
 * low-cardinality inputs (binary flags, small enumerations) the pseudonym leaks the input via
 * dictionary attack — those should not be marked {@link PII}.
 *
 * @since 0.2.0 (REPACKAGING.FULL step 26)
 */
public final class HmacPseudonymizer implements Pseudonymizer {

    private static final String ALGORITHM = "HmacSHA256";

    private final PseudonymKeyStore keyStore;
    private final String keyId;

    public HmacPseudonymizer(PseudonymKeyStore keyStore) {
        this(keyStore, keyStore.activeKeyId());
    }

    public HmacPseudonymizer(PseudonymKeyStore keyStore, String keyId) {
        this.keyStore = Objects.requireNonNull(keyStore, "keyStore");
        this.keyId = Objects.requireNonNull(keyId, "keyId");
    }

    @Override
    public String pseudonymize(String category, String plaintext) {
        Objects.requireNonNull(plaintext, "plaintext");
        byte[] key =
                keyStore.lookup(keyId)
                        .orElseThrow(
                                () ->
                                        new IllegalStateException(
                                                "no pseudonymization key registered under id "
                                                        + keyId));
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            byte[] tag = mac.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            // Optionally prefix with the category so different categories can never collide.
            String catPrefix =
                    (category == null || category.isEmpty()) ? "" : (category + ":");
            return catPrefix + toHex(tag);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM missing required algorithm " + ALGORITHM, e);
        } catch (java.security.InvalidKeyException e) {
            throw new IllegalStateException("invalid HMAC key for keyId=" + keyId, e);
        }
    }

    @Override
    public Optional<String> reidentify(String pseudonym, String category) {
        // HMAC is one-way; re-identification is impossible by design.
        return Optional.empty();
    }

    @Override
    public String keyId() {
        return keyId;
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }
}
