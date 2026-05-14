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

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.UnrecoverableKeyException;
import java.security.cert.CertificateException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * {@link PseudonymKeyStore} backed by a Java Cryptography Architecture (JCA) {@link KeyStore}
 * file (JKS / PKCS12). Keys are stored as {@code SecretKeyEntry} entries.
 *
 * <p>Reference implementation suitable for single-host deployments + integration tests.
 * Production deployments should consider Vault / KMS implementations (deferred to v0.2).
 *
 * @since 0.2.0 (REPACKAGING.FULL step 26)
 */
public final class JcaPseudonymKeyStore implements PseudonymKeyStore {

    private final KeyStore keyStore;
    private final char[] keyPassword;
    private final String activeKeyId;

    public JcaPseudonymKeyStore(Path keyStorePath, char[] storePassword,
                                char[] keyPassword, String activeKeyId)
            throws KeyStoreException, NoSuchAlgorithmException, CertificateException, IOException {
        Objects.requireNonNull(keyStorePath, "keyStorePath");
        this.keyPassword = Objects.requireNonNull(keyPassword, "keyPassword").clone();
        this.activeKeyId = Objects.requireNonNull(activeKeyId, "activeKeyId");
        this.keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream is = Files.newInputStream(keyStorePath)) {
            keyStore.load(is, storePassword);
        }
    }

    @Override
    public Optional<byte[]> lookup(String keyId) {
        try {
            if (!keyStore.containsAlias(keyId)) {
                return Optional.empty();
            }
            return Optional.ofNullable(keyStore.getKey(keyId, keyPassword))
                    .map(java.security.Key::getEncoded);
        } catch (KeyStoreException | NoSuchAlgorithmException | UnrecoverableKeyException e) {
            throw new IllegalStateException("failed to look up key " + keyId, e);
        }
    }

    @Override
    public Set<String> keyIds() {
        try {
            Set<String> out = new HashSet<>();
            keyStore.aliases().asIterator().forEachRemaining(out::add);
            return Collections.unmodifiableSet(out);
        } catch (KeyStoreException e) {
            throw new IllegalStateException("failed to list key aliases", e);
        }
    }

    @Override
    public String activeKeyId() {
        return activeKeyId;
    }
}
