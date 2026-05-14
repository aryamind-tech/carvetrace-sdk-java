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
package io.carvetrace.sdk.chain;

import io.carvetrace.protocol.content.ContentRef;
import io.carvetrace.protocol.event.CarveEvent;
import io.carvetrace.protocol.event.EventHash;
import io.carvetrace.protocol.producer.WriteResult;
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
 * <p>The interface preserves the operational contract of the original
 * {@code io.onde.store.producer.ProducerContext} : single-writer per producerId/shardId,
 * compare-and-swap chain extension, deterministic hash + signature.
 *
 * <p>This interface is the integration boundary that lets {@code EventProducer} (the fluent
 * SDK API) work against any backing store implementation.
 *
 * @since 0.2.0 (REPACKAGING.FULL Step 1)
 */
public interface ProducerContext extends Closeable {

    /** Producer identifier ({@code "payments"}, {@code "ai-inference"}, etc.). */
    String producerId();

    /** Shard identifier within the producer (default 0 for single-shard producers). */
    int shardId();

    /** Current chain head — the parent hash for the next write. {@link EventHash#GENESIS} when empty. */
    EventHash currentHead();

    /**
     * Sign and chain a new event with the given payload. Returns the produced {@link CarveEvent}
     * after it has been durably persisted to the backing store. Single-writer contract :
     * concurrent calls from the same instance are serialised internally.
     */
    WriteResult writeEvent(byte[] payload, byte[] schemaHash, List<EventHash> intendedAfter)
            throws IOException;

    /** Same as {@link #writeEvent(byte[], byte[], List)} with an additional {@code eventType} for the F1 index. */
    WriteResult writeEvent(byte[] payload, String eventType, byte[] schemaHash,
                           List<EventHash> intendedAfter) throws IOException;

    /**
     * Sign and chain an event whose payload is a {@link ContentRef} pointing at externally-stored
     * content. The chain stores ONLY the reference + content hash, not the bytes themselves.
     */
    WriteResult writeRefEvent(ContentRef contentRef, byte[] schemaHash,
                              List<EventHash> intendedAfter) throws IOException;

    /** Iterate the events in this producer's chain in chain order (genesis → head). */
    Iterator<CarveEvent> events();

    /** 32-byte SHA-256 of the producer's DER public key (matches CarveEvent.producerKeyFingerprint). */
    byte[] producerKeyFingerprint();

    /** Producer's signing keypair (DER-encoded ECDSA P-256). */
    KeyPair keyPair();

    @Override
    void close() throws IOException;
}
