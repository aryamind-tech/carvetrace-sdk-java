/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of CarveTrace commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE file). Commercial license terms apply.
 */
package com.carvetrace.sdk.session;

import com.carvetrace.protocol.ai.proto.AiInferenceEvent;
import com.carvetrace.protocol.ai.proto.DecisionSource;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pro.producer.EventProducer;
import com.google.protobuf.ByteString;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * One-line wrapper around a model call (CARVETRACE.LLM.PARITY 2026-06-02 — F5). Captures the input
 * bytes + output bytes of an inference at the point of call, computes SHA-256 of each, and emits a
 * fully-populated {@link AiInferenceEvent} on the producer's chain before returning the model's
 * output to the caller.
 *
 * <p>Usage :
 *
 * <pre>{@code
 * CarveInference.Context ctx = CarveInference.context()
 *         .producer(producer)
 *         .modelId("facebook/bart-large-mnli")
 *         .modelVersionHash(modelWeightsSha256)
 *         .governingPolicyHash(policyDocSha256)  // optional
 *         .build();
 *
 * // Opaque mode — just record the input/output couple :
 * byte[] outputBytes = CarveInference.observe(ctx, inputBytes, () -> model.infer(inputBytes));
 *
 * // Operator-declared mode — also surface the structured decision :
 * byte[] outputBytes = CarveInference.observe(ctx, inputBytes,
 *         () -> model.infer(inputBytes),
 *         outputBytes -> CarveInference.declaredDecision(extractVerdict(outputBytes), 0.94));
 * }</pre>
 *
 * <p>The recorded event is signed by the producer's key. Once the chain ingests it the auditor can
 * prove "these input bytes (or their hash) produced these output bytes (or their hash)" without any
 * post-hoc reconstruction.
 */
public final class CarveInference {

    private CarveInference() {}

    public static ContextBuilder context() {
        return new ContextBuilder();
    }

    // ----------------------------------------------------------------------
    // Public API — observe() in two flavours
    // ----------------------------------------------------------------------

    /**
     * Opaque-mode wrapper : record only the input/output blob hashes, no structured decision
     * extraction. The decoder will surface a first-class "(opaque output, no operator-declared
     * decision)" record when this event is read back.
     */
    public static byte[] observe(Context ctx, byte[] inputBytes, Supplier<byte[]> modelCall)
            throws IOException {
        return observe(ctx, inputBytes, modelCall, null);
    }

    /**
     * Operator-declared mode : in addition to the input/output couple the integrator extracts
     * structured fields (decision, confidence, reason codes) from the raw model output. The {@link
     * DeclaredDecision} struct carries them through ; provenance is recorded as {@link
     * DecisionSource#DECISION_SOURCE_OPERATOR_DECLARED}.
     */
    public static byte[] observe(
            Context ctx,
            byte[] inputBytes,
            Supplier<byte[]> modelCall,
            java.util.function.Function<byte[], DeclaredDecision> outputExtractor)
            throws IOException {
        Objects.requireNonNull(ctx, "ctx");
        Objects.requireNonNull(inputBytes, "inputBytes");
        Objects.requireNonNull(modelCall, "modelCall");

        byte[] inputHash = sha256(inputBytes);
        byte[] outputBytes = modelCall.get();
        Objects.requireNonNull(outputBytes, "model call returned null bytes");
        byte[] outputHash = sha256(outputBytes);

        AiInferenceEvent.Builder b =
                AiInferenceEvent.newBuilder()
                        .setModelId(ctx.modelId)
                        .setModelVersionHash(ByteString.copyFrom(ctx.modelVersionHash))
                        .setInferenceHlc(System.currentTimeMillis())
                        .setInputBlobHash(ByteString.copyFrom(inputHash))
                        .setOutputBlobHash(ByteString.copyFrom(outputHash));
        if (ctx.inputBlobStorageUri != null && !ctx.inputBlobStorageUri.isEmpty()) {
            b.setInputBlobStorageUri(ctx.inputBlobStorageUri);
        }
        if (ctx.outputBlobStorageUri != null && !ctx.outputBlobStorageUri.isEmpty()) {
            b.setOutputBlobStorageUri(ctx.outputBlobStorageUri);
        }
        if (ctx.subjectPseudonym != null && !ctx.subjectPseudonym.isEmpty()) {
            b.setSubjectPseudonym(ctx.subjectPseudonym);
        }
        if (ctx.inputDataReference != null && !ctx.inputDataReference.isEmpty()) {
            b.setInputDataReference(ctx.inputDataReference);
        }
        if (ctx.governingPolicyHash != null && ctx.governingPolicyHash.length == 32) {
            b.setGoverningPolicyHash(ByteString.copyFrom(ctx.governingPolicyHash));
        }
        if (outputExtractor != null) {
            DeclaredDecision dd = outputExtractor.apply(outputBytes);
            if (dd != null) {
                if (dd.decision != null) b.setDecision(dd.decision);
                b.setConfidence(dd.confidence);
                if (dd.reasonCodes != null) b.addAllReasonCodes(dd.reasonCodes);
                b.setDecisionSource(dd.source);
            }
        }
        // No extractor / extractor returned null → decision_source stays at proto3 default
        // (DECISION_SOURCE_NOT_DECLARED) and decision stays empty ; the read-side decoder
        // turns that into the honest "(opaque output, ...)" verdict.

        CarveEvent ignored =
                ctx.producer
                        .write()
                        .schemaHash(LifecycleSchemaHashes.AI_INFERENCE)
                        .payload(b.build())
                        .send();
        return outputBytes;
    }

    // ----------------------------------------------------------------------
    // Structured decision helpers
    // ----------------------------------------------------------------------

    /**
     * Convenience for the operator-declared case. Pass to {@link #observe} as the {@code
     * outputExtractor} return value when the integrator extracted the decision from the raw output.
     */
    public static DeclaredDecision declaredDecision(String decision, double confidence) {
        return new DeclaredDecision(
                decision, confidence, List.of(), DecisionSource.DECISION_SOURCE_OPERATOR_DECLARED);
    }

    /**
     * As {@link #declaredDecision(String, double)} but for models that emit structured fields
     * natively (JSON mode, function calling, constrained decoding). Provenance is recorded as
     * {@link DecisionSource#DECISION_SOURCE_MODEL_NATIVE} so a downstream auditor can distinguish
     * "the model said this" from "the operator extracted this from a blob".
     */
    public static DeclaredDecision modelNativeDecision(
            String decision, double confidence, List<String> reasonCodes) {
        return new DeclaredDecision(
                decision,
                confidence,
                reasonCodes == null ? List.of() : List.copyOf(reasonCodes),
                DecisionSource.DECISION_SOURCE_MODEL_NATIVE);
    }

    /** Operator-declared decision payload with reason codes. */
    public record DeclaredDecision(
            String decision, double confidence, List<String> reasonCodes, DecisionSource source) {}

    // ----------------------------------------------------------------------
    // Context + builder
    // ----------------------------------------------------------------------

    /** Immutable inference context — the per-deployment metadata that's stable across calls. */
    public static final class Context {
        final EventProducer producer;
        final String modelId;
        final byte[] modelVersionHash;
        final String subjectPseudonym;
        final String inputDataReference;
        final String inputBlobStorageUri;
        final String outputBlobStorageUri;
        final byte[] governingPolicyHash;

        private Context(ContextBuilder b) {
            this.producer = Objects.requireNonNull(b.producer, "producer");
            this.modelId = Objects.requireNonNull(b.modelId, "modelId");
            this.modelVersionHash = Objects.requireNonNull(b.modelVersionHash, "modelVersionHash");
            if (this.modelVersionHash.length != 32) {
                throw new IllegalArgumentException(
                        "modelVersionHash must be 32 bytes (SHA-256), got "
                                + this.modelVersionHash.length);
            }
            if (b.governingPolicyHash != null && b.governingPolicyHash.length != 32) {
                throw new IllegalArgumentException(
                        "governingPolicyHash must be 32 bytes when set, got "
                                + b.governingPolicyHash.length);
            }
            this.subjectPseudonym = b.subjectPseudonym;
            this.inputDataReference = b.inputDataReference;
            this.inputBlobStorageUri = b.inputBlobStorageUri;
            this.outputBlobStorageUri = b.outputBlobStorageUri;
            this.governingPolicyHash = b.governingPolicyHash;
        }
    }

    public static final class ContextBuilder {
        private EventProducer producer;
        private String modelId;
        private byte[] modelVersionHash;
        private String subjectPseudonym;
        private String inputDataReference;
        private String inputBlobStorageUri;
        private String outputBlobStorageUri;
        private byte[] governingPolicyHash;

        private ContextBuilder() {}

        public ContextBuilder producer(EventProducer p) {
            this.producer = p;
            return this;
        }

        public ContextBuilder modelId(String id) {
            this.modelId = id;
            return this;
        }

        public ContextBuilder modelVersionHash(byte[] hash) {
            this.modelVersionHash = hash;
            return this;
        }

        public ContextBuilder subjectPseudonym(String pseudonym) {
            this.subjectPseudonym = pseudonym;
            return this;
        }

        public ContextBuilder inputDataReference(String ref) {
            this.inputDataReference = ref;
            return this;
        }

        public ContextBuilder inputBlobStorageUri(String uri) {
            this.inputBlobStorageUri = uri;
            return this;
        }

        public ContextBuilder outputBlobStorageUri(String uri) {
            this.outputBlobStorageUri = uri;
            return this;
        }

        public ContextBuilder governingPolicyHash(byte[] hash) {
            this.governingPolicyHash = hash;
            return this;
        }

        public Context build() {
            return new Context(this);
        }
    }

    // ----------------------------------------------------------------------
    // SHA-256 helper
    // ----------------------------------------------------------------------

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
