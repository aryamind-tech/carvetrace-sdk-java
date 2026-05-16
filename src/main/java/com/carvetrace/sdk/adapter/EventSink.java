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

import com.carvetrace.protocol.event.CarveEvent;
import java.io.Closeable;
import java.util.List;

/**
 * Sink that receives fully-signed, hash-chained {@link CarveEvent} instances after the SDK has
 * signed and chained them. Used by the bridge/migrator/packager orchestrators as the persistence
 * boundary.
 *
 * <p>Implementations include:
 *
 * <ul>
 *   <li>{@code carvetrace-sdk-adapter-rocksdb} — writes into the standard Carvetrace column
 *       families ({@code cf_heads}, {@code cf_segments}, etc.) and the F-STORE-QUERY-1 indices
 *       ({@code cf_type_time}, {@code cf_seq}, {@code cf_schema}).
 *   <li>{@code carvetrace-sdk-adapter-file} — writes into a flat directory of one-event-per-file or
 *       builds a rolling archive set the CarvePackager reads.
 *   <li>{@code carvetrace-sdk-adapter-kafka} — republishes signed events to a downstream topic for
 *       evidence-aware consumers.
 *   <li>{@code carvetrace-sdk-adapter-s3} — uploads packaged {@code .ctp} archive objects directly.
 * </ul>
 *
 * <h2>Semantic contract</h2>
 *
 * <ul>
 *   <li>{@link #write(CarveEvent)} is blocking and durable on return. The orchestrator MAY
 *       checkpoint its source-side offset only after a successful {@code write} returns.
 *   <li>{@link #writeBatch(List)} is an optional batched form for sinks that benefit from grouping
 *       (RocksDB WriteBatch, S3 multipart). Default implementation calls {@link #write(CarveEvent)}
 *       in order.
 *   <li>{@link #flush()} forces all buffered writes durable. Idempotent.
 *   <li>{@link #close()} flushes and releases resources. Idempotent.
 * </ul>
 *
 * <h2>Idempotency</h2>
 *
 * <p>The same event (same {@code hash}) MAY be written more than once after a crash + retry.
 * Implementations MUST treat duplicate {@code hash} as a no-op (the {@code cf_dedup} family in
 * RocksDB; an idempotent put on S3; etc.) so that at-least-once orchestrators land at exactly-once
 * persistence.
 *
 * <h2>Optional capabilities</h2>
 *
 * <p>{@link #supportsDelete()} indicates whether the sink supports the {@link #delete(List)}
 * capability used by Step 25 retention. Most evidence sinks return {@code false} (immutability is
 * the point); customer-controlled archival sinks opt in.
 *
 * @since 0.2.0 (Decision 2 / pivot v0)
 */
public interface EventSink extends Closeable {

    /**
     * Logical identifier for the sink — typically a URI-like string (e.g. {@code
     * rocksdb:///var/data}, {@code file:///tmp/events/}, {@code kafka://broker/topic}, {@code
     * s3://bucket/prefix/}). Used for logging and operational metrics.
     */
    String sinkId();

    /**
     * Persist a single signed event durably. Blocks until durable. Duplicates (same {@code hash})
     * are no-ops.
     *
     * @throws java.io.UncheckedIOException for transient or non-recoverable I/O failures
     */
    void write(CarveEvent event);

    /**
     * Persist a batch of events durably. The default implementation calls {@link
     * #write(CarveEvent)} per element in order; sinks that benefit from batching should override.
     *
     * <p>Either all events in the batch are durably persisted, or the call throws — partial-batch
     * durability is implementation-defined and should be documented per sink.
     */
    default void writeBatch(List<CarveEvent> events) {
        for (CarveEvent e : events) {
            write(e);
        }
    }

    /** Force any buffered writes durable. Idempotent. */
    void flush();

    /**
     * Whether this sink supports the {@link #delete(List)} extension used by Step 25 retention.
     * Defaults to {@code false} — most evidence sinks are immutable by design.
     */
    default boolean supportsDelete() {
        return false;
    }

    /**
     * Optional retention extension (Step 25). Removes the events with the given hashes from the
     * primary sink AFTER they have been packaged into an archival {@code .ctp}. Implementations
     * SHOULD verify the archival proof was produced before honoring the delete.
     *
     * @throws UnsupportedOperationException if {@link #supportsDelete()} is {@code false}
     */
    default void delete(List<com.carvetrace.protocol.event.EventHash> hashes) {
        throw new UnsupportedOperationException(sinkId() + " does not support delete");
    }

    /** Flush and release resources. Idempotent. */
    @Override
    void close();
}
