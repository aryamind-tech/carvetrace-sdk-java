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
package com.carvetrace.sdk.pro.producer;

/**
 * Thrown by {@link EventProducer.WriteRequestBuilder#send()} when the caller-supplied schema hash
 * does not equal the descriptor-derived hash for the typed proto payload.
 *
 * <p>CARVETRACE.SCHEMA_INTEGRITY Phase 1 — the type discriminator (32-byte schema_hash) is no
 * longer trusted as a caller-asserted label. When the caller hands in a typed Message via {@link
 * EventProducer.WriteRequestBuilder#payload(com.google.protobuf.Message)}, the SDK derives the
 * canonical schema hash from the proto descriptor and (if the caller also explicitly set a {@code
 * schemaHash(...)} value) requires byte-equality. A mismatch means the caller is trying to stamp
 * payload bytes with a discriminator that does not match the payload's actual type — refused at the
 * SDK boundary so the attempt never reaches the chain.
 *
 * <p>This is a programmer error, not an operational fault — the exception is unchecked so the
 * caller's wrapper code does not need to declare it. Honest callers that omit {@code
 * schemaHash(...)} entirely never trigger it (the derived hash is used).
 */
public final class SchemaHashMismatchException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    public SchemaHashMismatchException(
            String messageFullName, byte[] derivedHash, byte[] callerHash) {
        super(
                "schemaHash mismatch for proto "
                        + messageFullName
                        + " : caller supplied "
                        + hex(callerHash)
                        + " but the descriptor-derived hash is "
                        + hex(derivedHash)
                        + ". The SDK refuses to stamp a payload with a discriminator that does not"
                        + " match the payload's actual type (CARVETRACE.SCHEMA_INTEGRITY Phase 1)."
                        + " Either omit .schemaHash(...) — the SDK derives the correct hash from"
                        + " the typed Message — or fix the caller to supply the matching hash"
                        + " constant from LifecycleSchemaHashes.");
    }

    private static String hex(byte[] b) {
        if (b == null) return "(null)";
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) s.append(String.format("%02x", x & 0xff));
        return s.toString();
    }
}
