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
package com.carvetrace.sdk.ingestion;

import com.carvetrace.protocol.event.EventHash;
import java.util.List;
import java.util.Objects;

/**
 * One inbound producer-side record handed to the drain loop. Carries the fully-typed {@code
 * writeEvent} arguments — no opaque header map, no stringly-typed encoding. Built by an ingestion
 * adapter (endpoint, internal buffer, future broker source) and consumed by the drain loop, which
 * calls {@code ProducerContext.writeEvent(payload, eventType, schemaHash, intendedAfter,
 * idempotencyToken)}.
 *
 * <p><strong>Preimage statement.</strong> This record transports data INTO the chain ; it does not
 * itself sign or hash. Only the producer context's {@code writeEvent} builds the canonical
 * preimage. Adapters MUST pass {@code payload} byte-identical to what the client supplied — any
 * mutation invalidates the chain hash.
 *
 * @param payload the filled proto bytes the client constructed at its decision point ; never {@code
 *     null}. Byte-identical to what gets signed.
 * @param eventType opaque domain label for the F-STORE-QUERY-1 type index ({@code "ai.inference"},
 *     {@code "human.oversight"}, …) ; may be empty but never {@code null}.
 * @param schemaHash 32-byte SHA-256 of the proto descriptor — bound into the canonical preimage.
 *     MUST match {@code LifecycleSchemaHashes.<EventName>} byte-for-byte at the engine, otherwise
 *     verifiers reject the event as schema-orphan. Never {@code null}.
 * @param intendedAfter causal predecessors (may be empty list, never {@code null}). The drain loop
 *     passes this through unchanged to {@code writeEvent}.
 * @param idempotencyToken REQUIRED for every ingestion adapter per the v0.4 ingestion-semantics
 *     contract — deterministic-per-source-message bytes (e.g. {@code sha256(client_request_id)},
 *     {@code sha256(kafka_topic + ":" + partition + ":" + offset)}, internal-buffer offset bytes).
 *     The dedup gate absorbs at-least-once redeliveries by hitting on this token. Tokenless
 *     ingestion is forbidden by contract ; constructor enforces non-empty.
 * @param sourcePosition opaque string handle that lets the adapter advance its upstream cursor
 *     after the chain write completes. For an internal RocksDB buffer this is the buffer offset
 *     ({@code "0000000000000042"}) ; for a future Kafka source this is {@code
 *     "topic:partition:offset"} ; for a REST endpoint this is the in-flight request id. Never
 *     {@code null} ; empty string is acceptable for sources with no external cursor.
 */
public record ProducerInboundRecord(
        byte[] payload,
        String eventType,
        byte[] schemaHash,
        List<EventHash> intendedAfter,
        byte[] idempotencyToken,
        String sourcePosition) {

    /** SHA-256 length in bytes — the canonical schemaHash width. */
    public static final int SCHEMA_HASH_LENGTH = 32;

    public ProducerInboundRecord {
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(schemaHash, "schemaHash");
        Objects.requireNonNull(intendedAfter, "intendedAfter");
        Objects.requireNonNull(idempotencyToken, "idempotencyToken");
        Objects.requireNonNull(sourcePosition, "sourcePosition");
        if (schemaHash.length != SCHEMA_HASH_LENGTH) {
            throw new IllegalArgumentException(
                    "schemaHash must be exactly "
                            + SCHEMA_HASH_LENGTH
                            + " bytes (got "
                            + schemaHash.length
                            + ")");
        }
        if (idempotencyToken.length == 0) {
            throw new IllegalArgumentException(
                    "idempotencyToken MUST be non-empty for every ingestion adapter — see"
                            + " ingestion-semantics.md. Tokenless writes are reserved for ad-hoc"
                            + " SDK callers and bypass the dedup gate.");
        }
        // Defensive copies of mutable inputs ; the record is otherwise effectively immutable.
        payload = payload.clone();
        schemaHash = schemaHash.clone();
        idempotencyToken = idempotencyToken.clone();
        intendedAfter = List.copyOf(intendedAfter);
    }

    /** Defensive copy on accessor — keeps the record immutable to consumers. */
    @Override
    public byte[] payload() {
        return payload.clone();
    }

    /** Defensive copy on accessor — keeps the record immutable to consumers. */
    @Override
    public byte[] schemaHash() {
        return schemaHash.clone();
    }

    /** Defensive copy on accessor — keeps the record immutable to consumers. */
    @Override
    public byte[] idempotencyToken() {
        return idempotencyToken.clone();
    }
}
