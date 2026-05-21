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

/**
 * Policy applied when an {@link InboundBuffer} is at capacity and a caller attempts to enqueue.
 *
 * <p>Unbounded buffers are forbidden by the v0.4 ingestion-semantics contract — they replicate the
 * existing outbox unbounded-growth gap (TD-016) and would degrade service-mode operability. The
 * buffer MUST be bounded and the operator MUST pick one of the two policies below.
 */
public enum InboundBufferFullPolicy {

    /**
     * Block the caller until capacity is available or the buffer is closed. Suitable when the
     * caller has its own backpressure mechanism (e.g. a server's connection-level flow control) and
     * can absorb the wait without timing out.
     */
    BLOCK,

    /**
     * Reject the enqueue with {@link InboundBufferFullException}. Suitable when the caller must
     * surface a clear error upstream (e.g. a REST endpoint returning 503 to the client) rather than
     * block. The client is expected to retry with the same idempotency token ; the dedup gate
     * absorbs the redelivery.
     */
    REJECT
}
