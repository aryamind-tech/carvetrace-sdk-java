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
/**
 * Producer-side ingestion SPI for the v0.4 service-mode build. A {@link
 * com.carvetrace.sdk.ingestion.ProducerEventSource} adapts an external INPUT (REST/gRPC endpoint,
 * internal RocksDB buffer, future broker source) to a sequential stream of {@link
 * com.carvetrace.sdk.ingestion.ProducerInboundRecord} instances that the drain loop hands to {@code
 * ProducerContext.writeEvent} — single-writer, dedup-gated.
 *
 * <p>The semantic contract is documented in {@code carvetrace/docs/service/ingestion-semantics.md}
 * : at-least-once delivery from the source, idempotent dedup at the chain, source-of-truth is the
 * chain's idem-index (not the broker offset). Adapters that own an external cursor implement {@link
 * com.carvetrace.sdk.ingestion.ProducerOffsetCommittable} so the drain loop can advance the
 * upstream cursor ONLY after the chain write returned a known result (Written or Deduplicated).
 *
 * <p><strong>Preimage statement.</strong> Nothing in this package touches a signed/hashed preimage.
 * The SPI transports already-filled proto bytes (provided by the client at its decision point) to
 * the writer. The writer is the only thing that builds the preimage and signs — see {@link
 * com.carvetrace.protocol.chain.HashComputer} and {@code RocksDbProducerContext.writeEvent}.
 *
 * <p>This is NOT a generalisation of the witness {@code EventSource} at {@code
 * com.carvetrace.sdk.packager.EventSource}. The two share a callback-driven shape but different
 * responsibility splits :
 *
 * <ul>
 *   <li>witness side : an untrusted external system emits opaque bytes ; the WITNESS owns the
 *       signing identity and derives event metadata.
 *   <li>producer side (this package) : the CLIENT owns the signing identity AND fills the
 *       structured proto at its decision point ; the ingestion adapter is a pure transport.
 * </ul>
 *
 * Conflating the two would degrade the producer-side contract (e.g. make {@code idempotencyToken}
 * optional / stringly-typed). Keeping them separate matches the v0.4 service-mode
 * ingestion-semantics doc.
 */
package com.carvetrace.sdk.ingestion;
