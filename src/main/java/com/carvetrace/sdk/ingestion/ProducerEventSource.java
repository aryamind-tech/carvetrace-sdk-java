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
 * Producer-side ingestion source. Adapts an external INPUT (REST/gRPC endpoint, internal RocksDB
 * buffer, future broker source) to a sequential stream of {@link ProducerInboundRecord} instances
 * fed to a drain loop.
 *
 * <p>The pipeline is :
 *
 * <pre>{@code
 * client fills proto → adapter produces ProducerInboundRecord → drain callback →
 * ProducerContext.writeEvent → dedup-gated chain extension
 * }</pre>
 *
 * <h2>Single-writer contract</h2>
 *
 * Implementations MUST invoke the callback sequentially on a single thread. The drain loop relies
 * on this : {@code ProducerContext.writeEvent} is single-writer per (producerId, shardId), enforced
 * by a {@code synchronized} method ; if a source dispatches concurrently, the chain-head CAS races
 * and {@code IOException} fires randomly. Multi-partition sources (Kafka with N partitions) MUST
 * funnel their N reader threads through a bounded queue drained by a single writer thread.
 *
 * <h2>Lifecycle</h2>
 *
 * <ol>
 *   <li>The factory constructs the source from its config.
 *   <li>The pipeline calls {@link #start} with its drain callback. The call blocks for the lifetime
 *       of the source — implementations poll their upstream and invoke {@code callback.accept(...)}
 *       per record, returning only when {@link #close} is invoked.
 *   <li>{@link #close} stops the loop and releases upstream resources. Subsequent {@link #start}
 *       calls are not supported — construct a fresh source.
 * </ol>
 *
 * <h2>External cursor advancement</h2>
 *
 * Sources that track an external upstream cursor (broker offset, buffer offset, CDC LSN) implement
 * {@link ProducerOffsetCommittable}. The drain loop notifies the source after the chain write
 * returned a known result (Written OR Deduplicated — both are "ack" states) so the cursor advances
 * only for records the chain accepted. Sources without external-cursor semantics (e.g. webhook
 * endpoint) simply do NOT implement {@link ProducerOffsetCommittable} — the drain loop detects via
 * {@code instanceof} and skips the call.
 *
 * <h2>Preimage statement</h2>
 *
 * This interface transports filled proto bytes ; it does NOT build or sign preimage. Only the
 * downstream {@code ProducerContext.writeEvent} (in {@code carvetrace-sdk-adapter-rocksdb})
 * computes the canonical preimage and signs.
 */
public interface ProducerEventSource extends AutoCloseable {

    /**
     * Begin polling the upstream. Blocks for the lifetime of the source ; each record is handed to
     * {@code callback}. Returns when {@link #close} is invoked or when the upstream signals
     * end-of-stream.
     *
     * <p>The callback is invoked sequentially on the polling thread ; implementations MUST NOT
     * invoke it concurrently. The drain loop relies on this to keep {@code
     * ProducerContext.writeEvent} single-writer.
     *
     * @param callback receives each {@link ProducerInboundRecord}. May throw runtime exceptions to
     *     signal a non-recoverable drain failure ; implementations SHOULD propagate the throw and
     *     stop the loop (the operator's pre-existing retry policy applies at a higher layer).
     */
    void start(Consumer<ProducerInboundRecord> callback);

    /**
     * Stop the polling loop. Idempotent — calling twice is a no-op. After {@code close} returns,
     * any in-flight {@link #start} call MUST have returned.
     */
    @Override
    void close();
}
