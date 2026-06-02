/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 * Proprietary commercial license.
 */
package com.carvetrace.sdk.session;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.carvetrace.protocol.ai.proto.AiInferenceEvent;
import com.carvetrace.protocol.ai.proto.DecisionSource;
import com.carvetrace.protocol.content.ContentRef;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.event.EventHash;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.protocol.producer.WriteResult;
import com.carvetrace.sdk.chain.ProducerContext;
import com.carvetrace.sdk.pro.producer.EventProducer;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.spec.ECGenParameterSpec;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.junit.jupiter.api.Test;

class CarveInferenceTest {

    @Test
    void opaque_observe_emits_inference_event_with_input_and_output_blob_hashes() throws Exception {
        Ctx ctx = new Ctx(generateKey());
        EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
        byte[] inputBytes = "user prompt".getBytes();
        byte[] expectedOutput = "model response".getBytes();
        CarveInference.Context inferenceCtx =
                CarveInference.context()
                        .producer(producer)
                        .modelId("test-model")
                        .modelVersionHash(new byte[32])
                        .build();

        byte[] returned = CarveInference.observe(inferenceCtx, inputBytes, () -> expectedOutput);

        assertArrayEquals(expectedOutput, returned, "observe returns the model's output verbatim");
        assertEquals(1, ctx.events.size(), "one inference event emitted");
        CarveEvent ev = ctx.events.get(0);
        assertArrayEquals(
                LifecycleSchemaHashes.AI_INFERENCE, ev.schemaHash(), "schema hash is AI_INFERENCE");
        AiInferenceEvent payload = AiInferenceEvent.parseFrom(ev.payload());
        assertEquals("test-model", payload.getModelId());
        assertArrayEquals(
                sha256(inputBytes),
                payload.getInputBlobHash().toByteArray(),
                "input_blob_hash = SHA-256(inputBytes)");
        assertArrayEquals(
                sha256(expectedOutput),
                payload.getOutputBlobHash().toByteArray(),
                "output_blob_hash = SHA-256(outputBytes)");
        // No structured decision supplied → source stays at proto3 default (NOT_DECLARED) and
        // decision is empty. The read-side decoder turns this into the "(opaque output, ...)"
        // verdict — pinned in AiInferenceEventDecoderTest.
        assertEquals(DecisionSource.DECISION_SOURCE_NOT_DECLARED, payload.getDecisionSource());
        assertEquals("", payload.getDecision());
    }

    @Test
    void operator_declared_observe_carries_decision_through() throws Exception {
        Ctx ctx = new Ctx(generateKey());
        EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
        CarveInference.Context inferenceCtx =
                CarveInference.context()
                        .producer(producer)
                        .modelId("classifier")
                        .modelVersionHash(new byte[32])
                        .build();

        CarveInference.observe(
                inferenceCtx,
                "cv".getBytes(),
                () -> "good fit verdict".getBytes(),
                outputBytes -> CarveInference.declaredDecision("good fit", 0.92));

        AiInferenceEvent payload = AiInferenceEvent.parseFrom(ctx.events.get(0).payload());
        assertEquals("good fit", payload.getDecision());
        assertEquals(0.92, payload.getConfidence());
        assertEquals(DecisionSource.DECISION_SOURCE_OPERATOR_DECLARED, payload.getDecisionSource());
    }

    @Test
    void model_native_decision_records_provenance() throws Exception {
        Ctx ctx = new Ctx(generateKey());
        EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
        CarveInference.Context inferenceCtx =
                CarveInference.context()
                        .producer(producer)
                        .modelId("gpt-4-fn")
                        .modelVersionHash(new byte[32])
                        .build();

        CarveInference.observe(
                inferenceCtx,
                "{}".getBytes(),
                () -> "{\"decision\":\"approve\"}".getBytes(),
                outputBytes -> CarveInference.modelNativeDecision("approve", 0.99, List.of("rc1")));

        AiInferenceEvent payload = AiInferenceEvent.parseFrom(ctx.events.get(0).payload());
        assertEquals("approve", payload.getDecision());
        assertEquals(DecisionSource.DECISION_SOURCE_MODEL_NATIVE, payload.getDecisionSource());
        assertEquals(List.of("rc1"), payload.getReasonCodesList());
    }

    @Test
    void governing_policy_hash_passes_through_when_set_on_context() throws Exception {
        byte[] policyHash = new byte[32];
        for (int i = 0; i < 32; i++) policyHash[i] = (byte) (0xA0 | i);
        Ctx ctx = new Ctx(generateKey());
        EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
        CarveInference.Context inferenceCtx =
                CarveInference.context()
                        .producer(producer)
                        .modelId("m")
                        .modelVersionHash(new byte[32])
                        .governingPolicyHash(policyHash)
                        .build();

        CarveInference.observe(inferenceCtx, new byte[] {1}, () -> new byte[] {2});

        AiInferenceEvent payload = AiInferenceEvent.parseFrom(ctx.events.get(0).payload());
        assertArrayEquals(policyHash, payload.getGoverningPolicyHash().toByteArray());
    }

    @Test
    void storage_uris_pass_through_when_set_on_context() throws Exception {
        Ctx ctx = new Ctx(generateKey());
        EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
        CarveInference.Context inferenceCtx =
                CarveInference.context()
                        .producer(producer)
                        .modelId("m")
                        .modelVersionHash(new byte[32])
                        .inputBlobStorageUri("s3://bucket/in/abc")
                        .outputBlobStorageUri("s3://bucket/out/abc")
                        .inputDataReference("req-id-42")
                        .build();

        CarveInference.observe(inferenceCtx, new byte[] {1}, () -> new byte[] {2});

        AiInferenceEvent p = AiInferenceEvent.parseFrom(ctx.events.get(0).payload());
        assertEquals("s3://bucket/in/abc", p.getInputBlobStorageUri());
        assertEquals("s3://bucket/out/abc", p.getOutputBlobStorageUri());
        assertEquals("req-id-42", p.getInputDataReference());
    }

    @Test
    void context_rejects_wrong_size_model_version_hash() throws Exception {
        Ctx ctx = new Ctx(generateKey());
        EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        CarveInference.context()
                                .producer(producer)
                                .modelId("m")
                                .modelVersionHash(new byte[16]) // wrong size
                                .build());
    }

    @Test
    void context_rejects_wrong_size_policy_hash() throws Exception {
        Ctx ctx = new Ctx(generateKey());
        EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        CarveInference.context()
                                .producer(producer)
                                .modelId("m")
                                .modelVersionHash(new byte[32])
                                .governingPolicyHash(new byte[10]) // wrong size
                                .build());
    }

    @Test
    void input_and_output_hashes_differ_when_inputs_differ() throws Exception {
        Ctx ctx = new Ctx(generateKey());
        EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
        CarveInference.Context inferenceCtx =
                CarveInference.context()
                        .producer(producer)
                        .modelId("m")
                        .modelVersionHash(new byte[32])
                        .build();

        CarveInference.observe(inferenceCtx, "alice".getBytes(), () -> "out1".getBytes());
        CarveInference.observe(inferenceCtx, "bob".getBytes(), () -> "out2".getBytes());

        AiInferenceEvent first = AiInferenceEvent.parseFrom(ctx.events.get(0).payload());
        AiInferenceEvent second = AiInferenceEvent.parseFrom(ctx.events.get(1).payload());
        assertNotEquals(
                first.getInputBlobHash(),
                second.getInputBlobHash(),
                "different inputs → different input_blob_hash");
        assertNotEquals(
                first.getOutputBlobHash(),
                second.getOutputBlobHash(),
                "different outputs → different output_blob_hash");
    }

    // ----------------------------------------------------------------------
    // helpers (Ctx mirrors the pattern in CarveSessionEndToEndTest)
    // ----------------------------------------------------------------------

    private KeyPair generateKey() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        return g.generateKeyPair();
    }

    private static byte[] sha256(byte[] data) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(data);
    }

    static final class Ctx implements ProducerContext {
        final List<CarveEvent> events = new ArrayList<>();
        EventHash head = EventHash.GENESIS;
        long seq = 0, hlc = 0;
        final KeyPair kp;

        Ctx(KeyPair kp) {
            this.kp = kp;
        }

        @Override
        public String producerId() {
            return "test";
        }

        @Override
        public int shardId() {
            return 0;
        }

        @Override
        public EventHash currentHead() {
            return head;
        }

        @Override
        public byte[] producerKeyFingerprint() {
            return new byte[32];
        }

        @Override
        public KeyPair keyPair() {
            return kp;
        }

        @Override
        public synchronized WriteResult writeEvent(
                byte[] payload, byte[] schemaHash, List<EventHash> intendedAfter) {
            byte[] sh = schemaHash == null ? new byte[32] : schemaHash;
            hlc++;
            seq++;
            byte[] hashBytes = new byte[32];
            for (int i = 0; i < 8; i++) hashBytes[i] = (byte) (seq >>> ((7 - i) * 8));
            EventHash h = new EventHash(hashBytes);
            CarveEvent e =
                    new CarveEvent(
                            h,
                            head,
                            hlc,
                            sh,
                            new byte[32],
                            payload,
                            new byte[64],
                            intendedAfter == null ? List.of() : intendedAfter);
            events.add(e);
            head = h;
            return new WriteResult.Written(e);
        }

        @Override
        public WriteResult writeEvent(
                byte[] payload,
                String eventType,
                byte[] schemaHash,
                List<EventHash> intendedAfter) {
            return writeEvent(payload, schemaHash, intendedAfter);
        }

        @Override
        public WriteResult writeRefEvent(
                ContentRef ref, byte[] schemaHash, List<EventHash> intendedAfter) {
            return writeEvent(ref.toString().getBytes(), schemaHash, intendedAfter);
        }

        @Override
        public Iterator<CarveEvent> events() {
            return events.iterator();
        }

        @Override
        public void close() {}
    }
}
