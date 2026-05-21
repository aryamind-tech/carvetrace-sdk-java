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
 * Thrown by {@link InboundBuffer#enqueue} when the buffer is at capacity and the configured {@link
 * InboundBufferFullPolicy} is {@link InboundBufferFullPolicy#REJECT}.
 *
 * <p>Endpoints catching this exception SHOULD return a 503-equivalent to the client with the same
 * {@code idempotencyToken} echoed back — the client may retry, and the dedup gate will absorb the
 * redelivery once capacity is available.
 */
public final class InboundBufferFullException extends RuntimeException {

    public InboundBufferFullException(long capacity, long pending) {
        super(
                "inbound buffer at capacity ("
                        + pending
                        + "/"
                        + capacity
                        + ") — caller MUST retry with the same idempotency token");
    }
}
