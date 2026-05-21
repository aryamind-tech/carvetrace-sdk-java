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

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Adapts an {@link InboundBuffer} (durable FIFO + bounded enqueue + commit cursor) to the {@link
 * ProducerEventSource} SPI consumed by the chain drain.
 *
 * <p>This is the bridge between the producer-side ingestion abstraction (endpoint writes INTO the
 * buffer) and the writer (drain pulls FROM the buffer through this adapter into {@code
 * ProducerContext.writeEvent}).
 *
 * <p>{@link ProducerOffsetCommittable#commitDurable} delegates to the buffer's commit cursor — the
 * drain loop calls it AFTER {@code writeEvent} returned a known result (Written OR Deduplicated),
 * implementing the chain-first commit order pinned in ingestion-semantics.md.
 *
 * <p><strong>Preimage statement.</strong> This adapter is pure transport — it does not read,
 * mutate, hash, or sign the underlying proto bytes. The buffer's pre-existing preimage statement
 * carries through unchanged.
 */
public final class BufferedProducerEventSource
        implements ProducerEventSource, ProducerOffsetCommittable {

    private final InboundBuffer buffer;

    public BufferedProducerEventSource(InboundBuffer buffer) {
        this.buffer = Objects.requireNonNull(buffer, "buffer");
    }

    @Override
    public void start(Consumer<ProducerInboundRecord> callback) {
        Objects.requireNonNull(callback, "callback");
        buffer.drain(callback);
    }

    @Override
    public void commitDurable(String sourcePosition) {
        buffer.commitDurable(sourcePosition);
    }

    @Override
    public void close() {
        buffer.close();
    }
}
