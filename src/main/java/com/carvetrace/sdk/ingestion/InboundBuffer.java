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

import java.util.function.Consumer;

/**
 * Durable, bounded FIFO ingestion buffer that decouples the ingestion endpoint (REST / gRPC /
 * future broker source) from the single-writer chain drain.
 *
 * <p>The buffer is the default "push" mode source for clients that do not own a broker. The
 * pipeline is :
 *
 * <pre>{@code
 * client POSTs filled proto → endpoint calls buffer.enqueue(record) → durable FIFO →
 * drain loop pulls records sequentially → ProducerContext.writeEvent → dedup-gated chain
 * }</pre>
 *
 * <h2>Bounded by contract</h2>
 *
 * The buffer MUST be bounded with an explicit {@link InboundBufferFullPolicy} (block or reject).
 * Unbounded buffers are forbidden — they replicate the existing outbox unbounded-growth gap.
 *
 * <h2>Durability</h2>
 *
 * Enqueued records MUST be persisted to disk before {@link #enqueue} returns. A process crash after
 * {@code enqueue} returned cannot lose the record. The buffer's persistent state survives restart :
 * a new instance reopened on the same data dir resumes drain at the un-committed cursor position.
 *
 * <h2>Chain-first commit order</h2>
 *
 * {@link #drain} delivers records sequentially to the callback. After the drain loop processes a
 * record (i.e. {@code writeEvent} returned Written OR Deduplicated — both are "ack" states), the
 * loop MUST call {@link #commitDurable} with the record's {@link
 * ProducerInboundRecord#sourcePosition()} to advance the buffer's cursor. Until commit, the record
 * remains pending : a crash before commit leads to a redelivery on restart, which the dedup gate
 * absorbs.
 *
 * <h2>Preimage statement</h2>
 *
 * The buffer transports already-filled proto bytes ; it does NOT build or sign preimage. The stored
 * bytes are byte-identical to what the client supplied and what {@code writeEvent} signs
 * downstream. Any in-buffer mutation would invalidate the chain hash.
 */
public interface InboundBuffer extends AutoCloseable {

    /**
     * Enqueue a record. Returns only after the record is durably persisted (WAL fsync).
     *
     * <p>If the buffer is at capacity, behaviour follows the configured {@link
     * InboundBufferFullPolicy} :
     *
     * <ul>
     *   <li>{@link InboundBufferFullPolicy#BLOCK} : blocks the caller until capacity is available
     *       or {@link #close} is invoked.
     *   <li>{@link InboundBufferFullPolicy#REJECT} : throws {@link InboundBufferFullException}.
     * </ul>
     *
     * @throws InterruptedException if BLOCK policy and the calling thread is interrupted while
     *     waiting for capacity.
     * @throws InboundBufferFullException if REJECT policy and the buffer is at capacity.
     */
    void enqueue(ProducerInboundRecord record) throws InterruptedException;

    /**
     * Drain pending (un-committed) records sequentially to the callback on the calling thread.
     * Blocks for the lifetime of the buffer — returns only after {@link #close} is invoked or the
     * upstream signals end-of-stream.
     *
     * <p>Records are delivered in enqueue order. The callback MUST process each record fully (write
     * to chain) and call {@link #commitDurable} with the record's sourcePosition BEFORE the next
     * record is delivered — the drain loop synchronously waits between deliveries.
     *
     * <p>Implementations MUST NOT invoke the callback concurrently. This is the contract the
     * dedup-gated {@code writeEvent} relies on.
     */
    void drain(Consumer<ProducerInboundRecord> callback);

    /**
     * Mark the record with the given sourcePosition (and any prior un-committed records) as durably
     * processed by the drain loop's downstream. The buffer MAY remove these records from durable
     * storage.
     *
     * <p>Idempotent : calling twice with the same sourcePosition is a no-op on the second call.
     * Necessary because the drain loop may retry the commit after a partial failure.
     */
    void commitDurable(String sourcePosition);

    /**
     * Current count of pending (un-committed, undelivered or delivered-but-uncommitted) records.
     */
    long pending();

    /** Maximum number of pending records the buffer will hold before the policy fires. */
    long capacity();

    /** The full-buffer policy this instance was constructed with. */
    InboundBufferFullPolicy fullPolicy();

    /**
     * Stop the drain loop and release resources. Idempotent. After {@code close} returns, any
     * in-flight {@link #drain} call MUST have returned, and pending {@link #enqueue} calls blocked
     * under BLOCK policy MUST be released (with an {@link InterruptedException}).
     */
    @Override
    void close();
}
