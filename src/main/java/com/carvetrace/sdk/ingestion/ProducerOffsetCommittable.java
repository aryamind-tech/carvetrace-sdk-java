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
 * Optional capability for {@link ProducerEventSource} implementations that track an external
 * upstream cursor (internal RocksDB buffer offset, Kafka consumer offset, Postgres CDC LSN, …).
 *
 * <p>The drain loop calls {@link #commitDurable} after {@code ProducerContext.writeEvent} returned
 * a known result (Written OR Deduplicated — both are "ack" states for at-least-once + dedup) so the
 * source advances its cursor ONLY for records the chain accepted. This implements the
 * <em>chain-first commit order</em> pinned by {@code ingestion-semantics.md} : the chain write is
 * the gate that decides whether the upstream may advance.
 *
 * <p>Sources without an external cursor (e.g. REST endpoint where the client is the cursor) do NOT
 * implement this interface. The drain loop detects the capability via {@code instanceof} and skips
 * the call.
 *
 * <p>Implementations MUST be idempotent : calling {@link #commitDurable} with the same {@code
 * sourcePosition} twice MUST be a no-op (necessary because the drain loop may retry a commit after
 * a partial failure).
 *
 * <p><strong>Preimage statement.</strong> Cursor advancement is an upstream-side concern ; it does
 * not interact with the canonical preimage in any way.
 */
public interface ProducerOffsetCommittable {

    /**
     * Durably advance the upstream cursor to (or past) the given source position. The drain loop
     * supplies the {@code sourcePosition} string from the just-accepted {@link
     * ProducerInboundRecord#sourcePosition()}.
     *
     * <p>Idempotent : calling twice with the same {@code sourcePosition} is a no-op on the second
     * call.
     */
    void commitDurable(String sourcePosition);
}
