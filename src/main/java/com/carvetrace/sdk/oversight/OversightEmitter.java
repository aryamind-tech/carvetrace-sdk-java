/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of CarveTrace commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE file). Commercial license terms apply.
 */
package com.carvetrace.sdk.oversight;

import com.carvetrace.protocol.ai.proto.HumanOversightEvent;
import com.carvetrace.protocol.ai.proto.OversightAction;
import com.carvetrace.protocol.event.EventHash;
import com.carvetrace.sdk.pro.producer.EventProducer;
import com.google.protobuf.ByteString;
import java.io.IOException;
import java.util.Objects;

/**
 * Emits a {@code HumanOversightEvent} when a method annotated {@code @CarveOversight} completes.
 * The framework invokes this after the user's review method returns.
 *
 * <p>Article 12.2(d) + Article 14 compliance : cryptographic binding between the oversight event
 * and the inference event proves the reviewer saw + decided + signed.
 *
 * <h2>CARVETRACE.SCHEMA_INTEGRITY Piece 0 — typed-proto reroute (2026-06-03)</h2>
 *
 * <p>Before this reroute the emitter wrote a hand-built UTF-8 {@code StringBuilder} of {@code
 * key=value\n} lines through the {@code payload(byte[])} escape hatch and never set a {@code
 * schemaHash} — events landed on the chain with {@code schema_hash = 32 zero bytes} and were
 * INVISIBLE to {@link com.carvetrace.verify.chain.OversightBindingVerifier} (which filters by
 * strict equality against {@link
 * com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes#HUMAN_OVERSIGHT}). The only thing
 * identifying them as "oversight" downstream was a forgeable text-prefix heuristic ({@code
 * head.startsWith("inference_event_hash=")}) in {@code EventTypeClassifier}. The spine of the
 * Article 14 claim therefore stood on a forgeable substring, not on a signed cryptographic
 * discriminator.
 *
 * <p>Now : the emitter builds a typed {@link HumanOversightEvent} (1:1 with the Python SDK's {@code
 * record_oversight}, see {@code carvetrace-sdk-python/carvetrace_sdk/oversight.py:184-198}) and
 * writes it via {@link EventProducer.WriteRequestBuilder#payload(com.google.protobuf.Message)}.
 * Phase 1 enforcement at the producer derives the canonical {@code
 * SHA-256(descriptor.toProto().toByteArray())} from the proto descriptor and stamps it as the
 * event's {@code schema_hash} — automatically, with no caller-side hash plumbing. The resulting
 * on-chain {@code schema_hash} equals {@code LifecycleSchemaHashes.HUMAN_OVERSIGHT} byte-for-byte,
 * the binding verifier now sees the event, and classification flows through the registered hash,
 * not the forgeable text prefix.
 *
 * @since 0.2.0 (REPACKAGING.FULL step 22)
 */
public final class OversightEmitter {

    private final EventProducer producer;

    /**
     * Out-of-band F1 query-index label kept for back-compat with the historical wire shape. Has
     * ZERO evidentiary weight ; the type discriminator is the proto's descriptor-derived {@code
     * schema_hash}. {@code carvetrace-sdk-python/carvetrace_sdk/oversight.py:205} uses the shorter
     * {@code "ai.oversight"} ; the two strings continue to coexist because they are query metadata,
     * not signed canonical fields.
     */
    private static final String EVENT_TYPE_LABEL = "ai.oversight.review";

    public OversightEmitter(EventProducer producer) {
        this.producer = Objects.requireNonNull(producer, "producer");
    }

    /**
     * Emit a HumanOversightEvent. The chain envelope's signature binds the producer's identity ;
     * the {@code reviewerSignature} parameter is the reviewer's personal ECDSA signature over the
     * canonical preimage (inference_event_hash || action || override_decision || rationale ||
     * reviewed_hlc).
     *
     * <p>The {@code action} parameter is parsed against {@link OversightAction} — accepts
     * "APPROVE", "OVERRIDE", "ESCALATE", "DEFER" (case-insensitive). Unrecognised strings raise
     * {@link IllegalArgumentException} ; the field is no longer free-form text.
     */
    public EventHash emit(
            EventHash inferenceEventHash,
            String reviewerId,
            String action,
            String overrideDecision,
            String rationale,
            byte[] reviewerKeyFingerprint,
            byte[] reviewerSignature)
            throws IOException {
        Objects.requireNonNull(inferenceEventHash, "inferenceEventHash");
        Objects.requireNonNull(reviewerId, "reviewerId");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(reviewerKeyFingerprint, "reviewerKeyFingerprint");
        Objects.requireNonNull(reviewerSignature, "reviewerSignature");

        long now = System.currentTimeMillis();
        OversightAction actionEnum = parseActionStrict(action);
        HumanOversightEvent.Builder b =
                HumanOversightEvent.newBuilder()
                        .setInferenceEventHash(
                                ByteString.copyFrom(inferenceEventHash.toByteArray()))
                        .setReviewerId(reviewerId)
                        .setAction(actionEnum)
                        .setRationale(rationale == null ? "" : rationale)
                        .setReviewedHlc(now)
                        .setReviewerKeyFingerprint(ByteString.copyFrom(reviewerKeyFingerprint))
                        .setReviewerSignature(ByteString.copyFrom(reviewerSignature));
        if (overrideDecision != null && !overrideDecision.isEmpty()) {
            b.setOverrideDecision(overrideDecision);
        }
        return producer.write()
                .payload(b.build())
                .eventType(EVENT_TYPE_LABEL)
                .intendedAfter(inferenceEventHash)
                .send()
                .hash();
    }

    /**
     * Strict string→enum parse for the {@code action} param. The pre-Piece-0 emitter accepted
     * arbitrary strings (they ended up as a {@code action=<whatever>\n} line in the text blob,
     * downstream tooling couldn't extract a meaningful action). The typed-proto path now requires a
     * recognised {@link OversightAction} ; surfaces unknown strings as a programmer error instead
     * of silently writing UNSPECIFIED.
     */
    private static OversightAction parseActionStrict(String action) {
        String upper = action.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (upper) {
            case "APPROVE" -> OversightAction.APPROVE;
            case "OVERRIDE" -> OversightAction.OVERRIDE;
            case "ESCALATE" -> OversightAction.ESCALATE;
            case "DEFER" -> OversightAction.DEFER;
            default ->
                    throw new IllegalArgumentException(
                            "unknown OversightAction '"
                                    + action
                                    + "' — expected APPROVE, OVERRIDE, ESCALATE, or DEFER");
        };
    }
}
