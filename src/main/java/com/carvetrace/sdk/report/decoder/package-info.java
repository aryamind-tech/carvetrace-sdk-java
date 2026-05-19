/*
 * Copyright (c) 2026 Aryamind SARL
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 */
/**
 * CARVETRACE.V04.RICH_REPORTS — payload decoder layer (Phase 1).
 *
 * <p>Decodes {@code CarveEvent} payload bytes into structured {@link
 * com.carvetrace.sdk.report.decoder.DecodedDecisionRecord} instances matching the consensus format
 * used by AI evidence platforms (TrueScreen, CertifiedData, FireTail) : {@code (record_id,
 * timestamp, actor, subject, decision, references, oversight, integrity)}.
 *
 * <p>Public entry point : {@link com.carvetrace.sdk.report.decoder.PayloadDecoderService}.
 *
 * <p>Architecture :
 *
 * <ul>
 *   <li>{@link com.carvetrace.sdk.report.decoder.PayloadDecoder} — SPI implemented by per-proto
 *       decoders. Returns {@code List<DecodedDecisionRecord>} so the {@code CompoundPayloadDecoder}
 *       can surface multiple sub-events from a single envelope.
 *   <li>{@link com.carvetrace.sdk.report.decoder.PayloadDecoderRegistry} — dispatch map keyed by
 *       both schema_hash bytes (top-level CarveEvent dispatch) and event_type string (SubEvent
 *       dispatch inside compounds).
 *   <li>5 first-class decoders : {@code AiInferenceEventDecoder}, {@code
 *       HumanOversightEventDecoder}, {@code BiometricMatchEventDecoder}, {@code
 *       ModelRegistrationEventDecoder}, {@code InferenceEventDecoder} (slim Annex IV variant —
 *       distinct from {@code AiInferenceEventDecoder} per RECON Q3).
 *   <li>{@link com.carvetrace.sdk.report.decoder.CompoundPayloadDecoder} — unpacks {@code
 *       CompoundPayload.sub_events} one level deep ; deeper nesting falls back to opaque per RECON
 *       Q2.
 *   <li>{@link com.carvetrace.sdk.report.decoder.RawPayloadFallbackDecoder} — produces a minimal
 *       {@link com.carvetrace.sdk.report.decoder.DecodedDecisionRecord} carrying just the payload
 *       SHA-256 and a {@code "raw_payload"} label for unknown schema_hashes.
 *   <li>{@link com.carvetrace.sdk.report.decoder.OperatorIdentityExtractor} — utility class (NOT a
 *       top-level decoder ; per RECON Q4) that converts an {@code OperatorIdentity} nested proto
 *       into an {@link com.carvetrace.sdk.report.decoder.Actor} record. Invoked from parent
 *       decoders that carry an operator field.
 * </ul>
 *
 * <p>Privacy modes : {@link com.carvetrace.sdk.report.decoder.PrivacyMode}. The injected {@link
 * com.carvetrace.sdk.pii.Pseudonymizer} is always audience-scoped (re-pseudonymizes the
 * already-pseudonymized subject IDs on the chain ; the producer's HMAC key never leaves the
 * customer) — see RECON Q1 / operator decision. For {@code INTERNAL} mode, pass an {@link
 * com.carvetrace.sdk.pii.IdentityPseudonymizer} (moved to the {@code pii} package per operator
 * decision P1.A — implementations of {@code Pseudonymizer} belong alongside {@code
 * HmacPseudonymizer} regardless of which subsystem consumes them).
 *
 * @since 0.4.0 — CARVETRACE.V04.RICH_REPORTS Phase 1
 */
package com.carvetrace.sdk.report.decoder;
