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

import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * {@link PseudonymKeyStore} that reads key material from environment variables (base64-encoded).
 * Convention : env var name is {@code CARVETRACE_PII_KEY_<KEY_ID_UPPERCASED>}.
 *
 * <p><strong>DEV / TEST ONLY.</strong> Do NOT use in production : env vars leak to crash dumps,
 * process listings, child processes, and many CI logs.
 *
 * @since 0.2.0 (REPACKAGING.FULL step 26)
 */
public final class EnvPseudonymKeyStore implements PseudonymKeyStore {

    private static final String ENV_PREFIX = "CARVETRACE_PII_KEY_";

    private final Map<String, String> env;
    private final String activeKeyId;

    public EnvPseudonymKeyStore(String activeKeyId) {
        this(activeKeyId, System.getenv());
    }

    public EnvPseudonymKeyStore(String activeKeyId, Map<String, String> env) {
        this.activeKeyId = Objects.requireNonNull(activeKeyId, "activeKeyId");
        this.env = Objects.requireNonNull(env, "env");
    }

    @Override
    public Optional<byte[]> lookup(String keyId) {
        Objects.requireNonNull(keyId, "keyId");
        String envName = ENV_PREFIX + keyId.toUpperCase().replace('-', '_');
        String b64 = env.get(envName);
        if (b64 == null || b64.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Base64.getDecoder().decode(b64));
    }

    @Override
    public Set<String> keyIds() {
        Set<String> out = new HashSet<>();
        for (String k : env.keySet()) {
            if (k.startsWith(ENV_PREFIX)) {
                out.add(k.substring(ENV_PREFIX.length()).toLowerCase().replace('_', '-'));
            }
        }
        return Collections.unmodifiableSet(out);
    }

    @Override
    public String activeKeyId() {
        return activeKeyId;
    }
}
