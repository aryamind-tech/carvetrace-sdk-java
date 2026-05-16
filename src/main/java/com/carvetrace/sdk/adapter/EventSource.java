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
package com.carvetrace.sdk.adapter;

import java.io.Closeable;
import java.util.Iterator;

/**
 * Source of raw event records consumed by the SDK's bridge and migrator orchestrators.
 *
 * <p>An implementation pulls records from an external system (Kafka topic, JDBC query result,
 * filesystem directory, CSV file, S3 listing, etc.) and yields {@link RawRecord} instances that the
 * SDK signs, chains, and forwards to a configured {@link EventSink}.
 *
 * <h2>Semantic modes</h2>
 *
 * <ul>
 *   <li><b>Live mode</b> — long-running, blocking-pull pattern. {@link #poll(java.time.Duration)}
 *       returns batches of new records as they arrive; the orchestrator (typically
 *       CarvetraceBridge) loops indefinitely. Used by {@code carvetrace-sdk-adapter-kafka}.
 *   <li><b>Batch mode</b> — one-shot enumeration. {@link #iterator()} yields all records from a
 *       fixed snapshot until exhaustion. Used by {@code carvetrace-sdk-adapter-jdbc} and {@code
 *       carvetrace-sdk-adapter-file} for CarveMigrator.
 * </ul>
 *
 * <p>An implementation declares which modes it supports via {@link #supportsLive()} and {@link
 * #supportsBatch()}; the orchestrator selects the appropriate method.
 *
 * <h2>Offset handling</h2>
 *
 * <p>Live-mode sources track consumed positions externally (Kafka offsets, file inode + byte
 * offset, etc.) and expose them via {@link RawRecord#sourceOffset()} so the orchestrator can
 * checkpoint progress for resumability after a crash. Batch-mode sources do not require this.
 *
 * <h2>Lifecycle</h2>
 *
 * <p>{@link #close()} releases any underlying connection, file handle, or thread pool. Idempotent.
 *
 * @since 0.2.0 (Decision 2 / pivot v0)
 */
public interface EventSource extends Closeable {

    /**
     * Logical identifier for the source — typically a URI-like string (e.g. {@code
     * kafka://broker:9092/topic-name}, {@code jdbc:postgres://host/db?table=events}, {@code
     * file:///var/data/}). Used for logging and checkpoint scoping.
     */
    String sourceId();

    /** True if this source supports the long-running {@link #poll(java.time.Duration)} loop. */
    boolean supportsLive();

    /** True if this source supports the bounded {@link #iterator()} enumeration. */
    boolean supportsBatch();

    /**
     * Live-mode poll. Blocks up to {@code timeout} waiting for new records. Returns an iterator
     * over the records that arrived during the window (may be empty if no records arrived).
     *
     * @throws UnsupportedOperationException if {@link #supportsLive()} is false
     */
    Iterator<RawRecord> poll(java.time.Duration timeout);

    /**
     * Batch-mode enumeration. Returns an iterator over all records from a fixed snapshot of the
     * source, blocking for I/O as needed. Iteration exhausts the source.
     *
     * @throws UnsupportedOperationException if {@link #supportsBatch()} is false
     */
    Iterator<RawRecord> iterator();

    /** Release underlying resources. Idempotent. */
    @Override
    void close();

    /**
     * One raw record produced by a {@link EventSource}. The {@code payload} bytes are uninterpreted
     * — the orchestrator passes them through to {@link com.carvetrace.sdk.EventSigner} and the
     * {@code HashComputer} preimage as-is.
     *
     * <p>{@code sourceOffset} is an opaque string the orchestrator persists as the checkpoint; the
     * source uses it to resume after a crash. May be empty for batch-mode sources.
     *
     * <p>{@code eventType} is the optional out-of-envelope domain identifier used by the
     * F-STORE-QUERY-1 index (cf_type_time). Empty string means the event is queryable by sequence
     * and schema only.
     */
    record RawRecord(byte[] payload, String sourceOffset, String eventType, long timestampMillis) {
        public RawRecord {
            if (payload == null) {
                throw new IllegalArgumentException("payload must not be null");
            }
            if (sourceOffset == null) {
                sourceOffset = "";
            }
            if (eventType == null) {
                eventType = "";
            }
        }
    }
}
