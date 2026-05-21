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
package com.carvetrace.sdk.chain;

import com.carvetrace.protocol.content.ContentRef;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.event.EventHash;
import com.carvetrace.protocol.producer.WriteResult;
import java.io.Closeable;
import java.io.IOException;
import java.security.KeyPair;
import java.util.Iterator;
import java.util.List;

/**
 * SDK-facing interface for the per-producer chain primitive — the "what" of writing a signed,
 * chained event without committing to a specific backing store. Implementations live in adapter
 * modules : {@code carvetrace-sdk-adapter-rocksdb} (default), {@code carvetrace-sdk-adapter-jdbc},
 * etc.
 *
 * <p>The interface preserves the operational contract of the original {@code
 * com.carvetrace.store.producer.ProducerContext} : single-writer per producerId/shardId,
 * compare-and-swap chain extension, deterministic hash + signature.
 *
 * <p>This interface is the integration boundary that lets {@code EventProducer} (the fluent SDK
 * API) work against any backing store implementation.
 *
 * @since 0.2.0 (REPACKAGING.FULL Step 1)
 */
public interface ProducerContext extends Closeable {

    /** Producer identifier ({@code "payments"}, {@code "ai-inference"}, etc.). */
    String producerId();

    /** Shard identifier within the producer (default 0 for single-shard producers). */
    int shardId();

    /**
     * Current chain head — the parent hash for the next write. {@link EventHash#GENESIS} when
     * empty.
     */
    EventHash currentHead();

    /**
     * Current producer sequence number — the seq of the last appended event, or {@code -1} for an
     * empty chain. Used by service-mode wiring (TSA scheduler's {@code chainSeqSupplier}) so the
     * scheduler can stamp anchors with a correct {@code covers_chain_seq_to} value.
     *
     * <p>Default implementation returns {@code -1L} — adapter implementations override to read from
     * their backing chain-head store. Returning -1 leaves the auto-config's default chain seq
     * supplier behaviour intact (anchors stamped with chain_seq=-1 visible as "chain not yet
     * initialized").
     */
    default long currentSeq() {
        return -1L;
    }

    /**
     * Sign and chain a new event with the given payload. Returns the produced {@link CarveEvent}
     * after it has been durably persisted to the backing store. Single-writer contract : concurrent
     * calls from the same instance are serialised internally.
     */
    WriteResult writeEvent(byte[] payload, byte[] schemaHash, List<EventHash> intendedAfter)
            throws IOException;

    /**
     * Same as {@link #writeEvent(byte[], byte[], List)} with an additional {@code eventType} for
     * the F1 index.
     */
    WriteResult writeEvent(
            byte[] payload, String eventType, byte[] schemaHash, List<EventHash> intendedAfter)
            throws IOException;

    /**
     * Full-form write : sign and chain an event with explicit {@code schemaHash} (which IS in the
     * canonical preimage) and an OPTIONAL {@code idempotencyToken} (which is NOT in the preimage —
     * it is only used by the implementation's dedup side-index, when present).
     *
     * <p>v0.1 conflated the dedup token with the schemaHash via a positional bug in {@link
     * com.carvetrace.sdk.pro.producer.EventProducer.WriteRequestBuilder#send()} : the token was
     * passed into the schemaHash slot, silently changing every signed event's canonical hash.
     * v0.1.1 separates the two concerns at the SDK level.
     *
     * <p>Default implementation : ignores {@code idempotencyToken} entirely and delegates to the
     * 4-arg {@link #writeEvent(byte[], String, byte[], List)} — preserving v0.1 behaviour for impls
     * that have not been migrated. Implementations that support dedup SHOULD override this method
     * to record the token in a side index ; they MUST NEVER pass the token into {@code
     * HashComputer.preimage(...)}.
     *
     * @param payload event body bytes (required)
     * @param eventType opaque domain label for the F-STORE-QUERY-1 type index ; empty string to
     *     skip
     * @param schemaHash 32-byte SHA-256 of the schema descriptor — bound into the canonical
     *     preimage
     * @param intendedAfter causal predecessors (may be empty list, never null)
     * @param idempotencyToken optional dedup key ; {@code null} to skip the dedup index entirely
     */
    default WriteResult writeEvent(
            byte[] payload,
            String eventType,
            byte[] schemaHash,
            List<EventHash> intendedAfter,
            byte[] idempotencyToken)
            throws IOException {
        // Default : ignore the token, preserve v0.1 behaviour. Impls that know how to dedup
        // should override and record the token in a side index.
        return writeEvent(payload, eventType, schemaHash, intendedAfter);
    }

    /**
     * Sign and chain an event whose payload is a {@link ContentRef} pointing at externally-stored
     * content. The chain stores ONLY the reference + content hash, not the bytes themselves.
     */
    WriteResult writeRefEvent(
            ContentRef contentRef, byte[] schemaHash, List<EventHash> intendedAfter)
            throws IOException;

    /** Iterate the events in this producer's chain in chain order (genesis → head). */
    Iterator<CarveEvent> events();

    /**
     * 32-byte SHA-256 of the producer's DER public key (matches CarveEvent.producerKeyFingerprint).
     */
    byte[] producerKeyFingerprint();

    /** Producer's signing keypair (DER-encoded ECDSA P-256). */
    KeyPair keyPair();

    @Override
    void close() throws IOException;
}
