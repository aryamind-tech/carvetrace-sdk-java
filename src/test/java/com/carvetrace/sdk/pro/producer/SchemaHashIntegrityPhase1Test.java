/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of Carvetrace commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE file). Commercial license terms apply.
 *
 * Unauthorized copying, distribution, modification, or use of this
 * file, via any medium, is strictly prohibited.
 */
package com.carvetrace.sdk.pro.producer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.carvetrace.protocol.ai.proto.AiInferenceEvent;
import com.carvetrace.protocol.ai.proto.AiSessionEvent;
import com.carvetrace.protocol.ai.proto.BiasMonitoringEvent;
import com.carvetrace.protocol.ai.proto.BiometricMatchEvent;
import com.carvetrace.protocol.ai.proto.DatasetReferenceEvent;
import com.carvetrace.protocol.ai.proto.HumanOversightEvent;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.event.EventHash;
import com.carvetrace.protocol.evidence_ai.proto.InferenceEvent;
import com.carvetrace.protocol.evidence_ai.proto.ModelRegistrationEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.protocol.lifecycle.proto.AggregationPartial;
import com.carvetrace.protocol.lifecycle.proto.ConsumerError;
import com.carvetrace.protocol.lifecycle.proto.ExternalTimeAnchor;
import com.carvetrace.protocol.lifecycle.proto.IndexEntry;
import com.carvetrace.protocol.lifecycle.proto.NodeCertRotated;
import com.carvetrace.protocol.lifecycle.proto.NodeTrustEstablished;
import com.carvetrace.protocol.lifecycle.proto.NodeTrustRevoked;
import com.carvetrace.protocol.lifecycle.proto.ProducerRegistered;
import com.carvetrace.protocol.lifecycle.proto.ReportEmittedEvent;
import com.carvetrace.protocol.lifecycle.proto.RetentionEnforcement;
import com.carvetrace.protocol.lifecycle.proto.RetentionPolicyDeclaration;
import com.carvetrace.protocol.lifecycle.proto.RetentionProof;
import com.carvetrace.protocol.lifecycle.proto.SegmentRotation;
import com.carvetrace.protocol.lifecycle.proto.SubjectKeyRevocation;
import com.carvetrace.protocol.producer.WriteResult;
import com.carvetrace.sdk.chain.ProducerContext;
import com.google.protobuf.Message;
import java.io.IOException;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * CARVETRACE.SCHEMA_INTEGRITY Phase 1 — pins the contract that the SDK's typed-payload write
 * path DERIVES the schema_hash from the proto descriptor (and refuses a caller-supplied
 * mismatch with a typed {@link SchemaHashMismatchException}).
 *
 * <p>SMOKE 1 (honest path) : for every typed proto enumerated in {@link LifecycleSchemaHashes},
 * a write through {@code WriteRequestBuilder.payload(Message)} produces a schema_hash
 * byte-identical to the existing {@code LifecycleSchemaHashes} constant. Proves the Phase 1
 * derive path is hash-stable for ALL existing typed protos — no chain orphaning.
 *
 * <p>SMOKE 2 (attack path) : a caller packs payload X but stamps a wrong schema_hash → the
 * SDK refuses the write at {@code .send()} with a typed {@link SchemaHashMismatchException}.
 * The check fires BEFORE any bytes leave the SDK.
 *
 * <p>SMOKE 3 lives in carvetrace-verify's existing Piece 1 + H2 harness (no edit needed —
 * the binding verifier's contract is untouched ; Phase 1 only adds a write-side gate).
 */
class SchemaHashIntegrityPhase1Test {

    /** Capturing fake ProducerContext that records what WriteRequestBuilder.send() passes in. */
    private static final class CapturingContext implements ProducerContext {
        byte[] lastPayload;
        String lastEventType;
        byte[] lastSchemaHash;

        @Override
        public String producerId() {
            return "test-producer";
        }

        @Override
        public int shardId() {
            return 0;
        }

        @Override
        public EventHash currentHead() {
            return EventHash.GENESIS;
        }

        @Override
        public byte[] producerKeyFingerprint() {
            return new byte[32];
        }

        @Override
        public java.security.KeyPair keyPair() {
            return null;
        }

        @Override
        public WriteResult writeEvent(
                byte[] payload, byte[] schemaHash, List<EventHash> intendedAfter) {
            return writeEvent(payload, "", schemaHash, intendedAfter);
        }

        @Override
        public WriteResult writeEvent(
                byte[] payload,
                String eventType,
                byte[] schemaHash,
                List<EventHash> intendedAfter) {
            return writeEvent(payload, eventType, schemaHash, intendedAfter, null);
        }

        @Override
        public WriteResult writeEvent(
                byte[] payload,
                String eventType,
                byte[] schemaHash,
                List<EventHash> intendedAfter,
                byte[] idempotencyToken) {
            this.lastPayload = payload;
            this.lastEventType = eventType;
            this.lastSchemaHash = schemaHash;
            // Return a minimal Written verdict ; the producer wraps it back into a CarveEvent.
            CarveEvent ev =
                    new CarveEvent(
                            EventHash.GENESIS,
                            EventHash.GENESIS,
                            0,
                            schemaHash,
                            new byte[32],
                            payload,
                            new byte[0],
                            List.of());
            return new WriteResult.Written(ev);
        }

        @Override
        public WriteResult writeRefEvent(
                com.carvetrace.protocol.content.ContentRef ref,
                byte[] idempotencyToken,
                List<EventHash> intendedAfter) {
            throw new UnsupportedOperationException("not used in this test");
        }

        @Override
        public Iterator<CarveEvent> events() {
            return java.util.Collections.emptyIterator();
        }

        @Override
        public void close() {}
    }

    /** All typed protos referenced by LifecycleSchemaHashes, with a minimal valid instance. */
    private static Map<String, ProtoFixture> typedProtos() {
        Map<String, ProtoFixture> out = new LinkedHashMap<>();
        out.put(
                "SEGMENT_ROTATION",
                new ProtoFixture(
                        SegmentRotation.newBuilder().build(),
                        LifecycleSchemaHashes.SEGMENT_ROTATION));
        out.put(
                "AGGREGATION_PARTIAL",
                new ProtoFixture(
                        AggregationPartial.newBuilder().build(),
                        LifecycleSchemaHashes.AGGREGATION_PARTIAL));
        out.put(
                "INDEX_ENTRY",
                new ProtoFixture(
                        IndexEntry.newBuilder().build(), LifecycleSchemaHashes.INDEX_ENTRY));
        out.put(
                "NODE_TRUST_ESTABLISHED",
                new ProtoFixture(
                        NodeTrustEstablished.newBuilder().build(),
                        LifecycleSchemaHashes.NODE_TRUST_ESTABLISHED));
        out.put(
                "NODE_CERT_ROTATED",
                new ProtoFixture(
                        NodeCertRotated.newBuilder().build(),
                        LifecycleSchemaHashes.NODE_CERT_ROTATED));
        out.put(
                "NODE_TRUST_REVOKED",
                new ProtoFixture(
                        NodeTrustRevoked.newBuilder().build(),
                        LifecycleSchemaHashes.NODE_TRUST_REVOKED));
        out.put(
                "PRODUCER_REGISTERED",
                new ProtoFixture(
                        ProducerRegistered.newBuilder().build(),
                        LifecycleSchemaHashes.PRODUCER_REGISTERED));
        out.put(
                "CONSUMER_ERROR",
                new ProtoFixture(
                        ConsumerError.newBuilder().build(), LifecycleSchemaHashes.CONSUMER_ERROR));
        out.put(
                "EXTERNAL_TIME_ANCHOR",
                new ProtoFixture(
                        ExternalTimeAnchor.newBuilder().build(),
                        LifecycleSchemaHashes.EXTERNAL_TIME_ANCHOR));
        out.put(
                "MODEL_REGISTRATION",
                new ProtoFixture(
                        ModelRegistrationEvent.newBuilder().build(),
                        LifecycleSchemaHashes.MODEL_REGISTRATION));
        out.put(
                "DATASET_REFERENCE",
                new ProtoFixture(
                        DatasetReferenceEvent.newBuilder().build(),
                        LifecycleSchemaHashes.DATASET_REFERENCE));
        out.put(
                "BIAS_MONITORING",
                new ProtoFixture(
                        BiasMonitoringEvent.newBuilder().build(),
                        LifecycleSchemaHashes.BIAS_MONITORING));
        out.put(
                "BIOMETRIC_MATCH",
                new ProtoFixture(
                        BiometricMatchEvent.newBuilder().build(),
                        LifecycleSchemaHashes.BIOMETRIC_MATCH));
        out.put(
                "AI_SESSION_EVENT",
                new ProtoFixture(
                        AiSessionEvent.newBuilder().build(),
                        LifecycleSchemaHashes.AI_SESSION_EVENT));
        out.put(
                "AI_INFERENCE",
                new ProtoFixture(
                        AiInferenceEvent.newBuilder().build(),
                        LifecycleSchemaHashes.AI_INFERENCE));
        out.put(
                "HUMAN_OVERSIGHT",
                new ProtoFixture(
                        HumanOversightEvent.newBuilder().build(),
                        LifecycleSchemaHashes.HUMAN_OVERSIGHT));
        out.put(
                "INFERENCE",
                new ProtoFixture(
                        InferenceEvent.newBuilder().build(), LifecycleSchemaHashes.INFERENCE));
        out.put(
                "RETENTION_POLICY_DECLARATION",
                new ProtoFixture(
                        RetentionPolicyDeclaration.newBuilder().build(),
                        LifecycleSchemaHashes.RETENTION_POLICY_DECLARATION));
        out.put(
                "RETENTION_ENFORCEMENT",
                new ProtoFixture(
                        RetentionEnforcement.newBuilder().build(),
                        LifecycleSchemaHashes.RETENTION_ENFORCEMENT));
        out.put(
                "RETENTION_PROOF",
                new ProtoFixture(
                        RetentionProof.newBuilder().build(),
                        LifecycleSchemaHashes.RETENTION_PROOF));
        out.put(
                "SUBJECT_KEY_REVOCATION",
                new ProtoFixture(
                        SubjectKeyRevocation.newBuilder().build(),
                        LifecycleSchemaHashes.SUBJECT_KEY_REVOCATION));
        out.put(
                "REPORT_EMITTED",
                new ProtoFixture(
                        ReportEmittedEvent.newBuilder().build(),
                        LifecycleSchemaHashes.REPORT_EMITTED));
        return out;
    }

    @Test
    void smoke_1_honest_path_every_typed_proto_produces_constant_hash() throws IOException {
        Map<String, ProtoFixture> protos = typedProtos();
        assertEquals(22, protos.size(), "typed-proto enumeration size guard");
        for (Map.Entry<String, ProtoFixture> e : protos.entrySet()) {
            CapturingContext ctx = new CapturingContext();
            EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
            producer.write().payload(e.getValue().proto).send();
            assertArrayEquals(
                    e.getValue().expectedHash,
                    ctx.lastSchemaHash,
                    "Phase 1 honest-path derivation drifted for "
                            + e.getKey()
                            + " — would orphan existing chains");
        }
    }

    @Test
    void smoke_2a_attack_path_mismatched_caller_hash_rejected_at_sdk() {
        CapturingContext ctx = new CapturingContext();
        EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
        AiInferenceEvent inferencePayload = AiInferenceEvent.newBuilder().build();
        // Attack : pack an AiInferenceEvent payload but stamp the HUMAN_OVERSIGHT hash.
        SchemaHashMismatchException ex =
                assertThrows(
                        SchemaHashMismatchException.class,
                        () ->
                                producer.write()
                                        .payload(inferencePayload)
                                        .schemaHash(LifecycleSchemaHashes.HUMAN_OVERSIGHT)
                                        .send(),
                        "SDK MUST refuse a stamp mismatch — no bytes should reach the chain");
        assertTrue(
                ex.getMessage().contains("schemaHash mismatch"),
                "exception message MUST identify the integrity violation : " + ex.getMessage());
        assertTrue(
                ex.getMessage().contains("AiInferenceEvent"),
                "exception MUST name the actual payload type : " + ex.getMessage());
        // Capturing context MUST be untouched — the write was refused BEFORE writeEvent.
        assertEquals(
                null,
                ctx.lastSchemaHash,
                "SDK refusal MUST happen BEFORE the write reaches the underlying context");
    }

    @Test
    void smoke_2b_honest_caller_omitting_schema_hash_succeeds_with_derived_value() {
        CapturingContext ctx = new CapturingContext();
        EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
        AiInferenceEvent inferencePayload = AiInferenceEvent.newBuilder().build();
        try {
            producer.write().payload(inferencePayload).send();
        } catch (IOException ioe) {
            throw new RuntimeException(ioe);
        }
        assertArrayEquals(
                LifecycleSchemaHashes.AI_INFERENCE,
                ctx.lastSchemaHash,
                "omitting schemaHash() MUST yield the descriptor-derived value");
    }

    @Test
    void smoke_2c_matching_explicit_hash_passes_through_unchanged() {
        CapturingContext ctx = new CapturingContext();
        EventProducer producer = EventProducer.wrap(ctx).acknowledgePiiSelfManaged();
        AiInferenceEvent inferencePayload = AiInferenceEvent.newBuilder().build();
        try {
            producer.write()
                    .payload(inferencePayload)
                    .schemaHash(LifecycleSchemaHashes.AI_INFERENCE) // matches derived
                    .send();
        } catch (IOException ioe) {
            throw new RuntimeException(ioe);
        }
        assertArrayEquals(
                LifecycleSchemaHashes.AI_INFERENCE,
                ctx.lastSchemaHash,
                "matching explicit schemaHash MUST pass through and equal the derived value");
    }

    private record ProtoFixture(Message proto, byte[] expectedHash) {}
}
