/*
 * Copyright (c) 2026 Aryamind SARL
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 */
package com.carvetrace.sdk.report.decoder;

import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.sdk.pii.Pseudonymizer;
import java.util.List;

/**
 * SPI implemented once per payload proto type. Decoders are registered in a {@link
 * PayloadDecoderRegistry} keyed on the producer's schema_hash (top-level dispatch) and optionally
 * on the event-type string used for compound sub-events.
 *
 * <p>Returns {@code List<DecodedDecisionRecord>} rather than {@code Optional<...>} so the
 * compound-payload decoder can surface multiple sub-events from a single envelope. Non-compound
 * decoders return either a singleton list (happy path) or an empty list (malformed payload).
 *
 * <p>Each implementation must :
 *
 * <ol>
 *   <li>Parse the payload bytes from {@link CarveEvent#payload()} via the matching proto's {@code
 *       parseFrom(byte[])}.
 *   <li>Map the parsed proto fields to the consensus shape (Actor / Subject / Decision / References
 *       / HumanOversight).
 *   <li>Apply the injected {@link Pseudonymizer} to any subject / reviewer identifier fields. For
 *       {@link PrivacyMode#INTERNAL} the caller passes an {@link IdentityPseudonymizer}
 *       (pass-through).
 *   <li>Honour the privacy mode : in {@link PrivacyMode#PUBLIC}, replace free-text fields
 *       (decision.selectedOption, decision.rationaleSummary, decision.reasonCodes,
 *       oversight.rationale) with {@link PrivacyAnnotation#REDACTED_SENTINEL} and record the
 *       redaction in the returned {@link PrivacyAnnotation#redactedFields()}.
 *   <li>Return an empty list when the payload bytes fail to parse — never throw.
 * </ol>
 */
public interface PayloadDecoder {

    /**
     * Decode a CarveEvent's payload bytes into one or more structured decision records.
     *
     * @param event the source CarveEvent. Decoder reads {@code event.payload()}, {@code
     *     event.hash()}, {@code event.parentHash()}, {@code event.hlc()}, and {@code
     *     event.producerSignature()} as needed to populate the decoded record.
     * @param mode the privacy mode to apply (controls redaction of free-text fields).
     * @param pseudonymizer the audience-scoped pseudonymizer to apply to subject + reviewer
     *     identifiers. For {@link PrivacyMode#INTERNAL}, pass an {@link IdentityPseudonymizer}.
     * @return a list of decoded records ; empty when the payload is unparseable. Singleton for
     *     non-compound payloads.
     */
    List<DecodedDecisionRecord> decode(
            CarveEvent event, PrivacyMode mode, Pseudonymizer pseudonymizer);

    /**
     * Identifier of the proto type this decoder handles, for compound sub-event dispatch. The
     * convention matches {@link com.carvetrace.sdk.aiact.AiActEvents}' {@code EVENT_TYPE_*}
     * constants (lowercase dot-separated, e.g. {@code "ai.inference"}, {@code
     * "ai.human_oversight"}).
     */
    String eventTypeLabel();

    /**
     * 32-byte SHA-256 of the proto descriptor — the same convention as {@link
     * com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes} entries. Used by the {@link
     * PayloadDecoderRegistry} to index decoders for top-level CarveEvent dispatch. Returns {@code
     * null} for the compound decoder (which dispatches via the wrapping codec, not via
     * schema_hash).
     */
    byte[] schemaHash();
}
