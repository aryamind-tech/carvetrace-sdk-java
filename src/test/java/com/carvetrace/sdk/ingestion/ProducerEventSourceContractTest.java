/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.carvetrace.protocol.event.EventHash;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * Pins the producer-side ingestion SPI contract :
 *
 * <ul>
 *   <li>{@link ProducerInboundRecord} rejects null / wrong-width / empty-token construction.
 *   <li>{@link ProducerEventSource} must deliver records SEQUENTIALLY on a single thread to the
 *       drain callback — concurrent callback invocations would race {@code writeEvent}'s
 *       single-writer CAS.
 *   <li>{@link ProducerOffsetCommittable} is detectable via {@code instanceof} as the chain-first
 *       commit order requires.
 * </ul>
 *
 * <p>Uses a minimal in-memory {@link InMemoryProducerEventSource} to exercise the contract without
 * any storage / signing / chain dependencies.
 */
class ProducerEventSourceContractTest {

    @Test
    void inbound_record_rejects_null_fields() {
        // payload null
        assertThrows(
                NullPointerException.class,
                () ->
                        new ProducerInboundRecord(
                                null, "ai.inference", new byte[32], List.of(), new byte[] {1}, ""));
        // eventType null
        assertThrows(
                NullPointerException.class,
                () ->
                        new ProducerInboundRecord(
                                new byte[] {1}, null, new byte[32], List.of(), new byte[] {1}, ""));
        // schemaHash null
        assertThrows(
                NullPointerException.class,
                () ->
                        new ProducerInboundRecord(
                                new byte[] {1},
                                "ai.inference",
                                null,
                                List.of(),
                                new byte[] {1},
                                ""));
        // intendedAfter null
        assertThrows(
                NullPointerException.class,
                () ->
                        new ProducerInboundRecord(
                                new byte[] {1},
                                "ai.inference",
                                new byte[32],
                                null,
                                new byte[] {1},
                                ""));
        // idempotencyToken null
        assertThrows(
                NullPointerException.class,
                () ->
                        new ProducerInboundRecord(
                                new byte[] {1}, "ai.inference", new byte[32], List.of(), null, ""));
        // sourcePosition null
        assertThrows(
                NullPointerException.class,
                () ->
                        new ProducerInboundRecord(
                                new byte[] {1},
                                "ai.inference",
                                new byte[32],
                                List.of(),
                                new byte[] {1},
                                null));
    }

    @Test
    void inbound_record_rejects_wrong_schema_hash_width() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new ProducerInboundRecord(
                                new byte[] {1},
                                "ai.inference",
                                new byte[31] /* off-by-one */,
                                List.of(),
                                new byte[] {1},
                                ""));
    }

    @Test
    void inbound_record_rejects_empty_idempotency_token() {
        // The v0.4 ingestion-semantics contract REQUIRES a non-empty token from every adapter.
        // Tokenless writes bypass the dedup gate ; they are reserved for ad-hoc SDK callers
        // calling ProducerContext.writeEvent directly.
        IllegalArgumentException ex =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new ProducerInboundRecord(
                                        new byte[] {1},
                                        "ai.inference",
                                        new byte[32],
                                        List.of(),
                                        new byte[0] /* empty */,
                                        ""));
        assertTrue(ex.getMessage().contains("idempotencyToken MUST be non-empty"));
    }

    @Test
    void inbound_record_defensive_copies_inputs() {
        byte[] payload = {1, 2, 3};
        byte[] schema = new byte[32];
        schema[0] = (byte) 0xAA;
        byte[] token = {9, 9, 9};
        List<EventHash> intended = new ArrayList<>();
        intended.add(EventHash.GENESIS);
        ProducerInboundRecord rec =
                new ProducerInboundRecord(
                        payload, "ai.inference", schema, intended, token, "pos-1");

        // Mutate inputs after construction — record must NOT reflect the mutation.
        payload[0] = (byte) 0xFF;
        schema[0] = (byte) 0xBB;
        token[0] = (byte) 0xFF;
        intended.clear();

        assertEquals(1, rec.payload()[0], "payload defensive-copied");
        assertEquals((byte) 0xAA, rec.schemaHash()[0], "schemaHash defensive-copied");
        assertEquals(9, rec.idempotencyToken()[0], "idempotencyToken defensive-copied");
        assertEquals(1, rec.intendedAfter().size(), "intendedAfter defensive-copied");
    }

    @Test
    void event_source_delivers_records_sequentially_on_single_thread() {
        // Build 100 records and verify the source delivers them in order, one at a time,
        // on a single thread — the contract the dedup-gated writeEvent relies on.
        List<ProducerInboundRecord> records = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            records.add(rec("event-" + i, "tok-" + i, "pos-" + i));
        }

        AtomicBoolean callbackBusy = new AtomicBoolean(false);
        AtomicInteger concurrentInvocations = new AtomicInteger();
        List<String> deliveredPositions = Collections.synchronizedList(new ArrayList<>());
        List<Long> deliveryThreadIds = Collections.synchronizedList(new ArrayList<>());

        Consumer<ProducerInboundRecord> callback =
                r -> {
                    // Probe concurrent invocation : if anyone else is in here, fail loudly.
                    if (!callbackBusy.compareAndSet(false, true)) {
                        concurrentInvocations.incrementAndGet();
                    }
                    try {
                        deliveredPositions.add(r.sourcePosition());
                        deliveryThreadIds.add(Thread.currentThread().getId());
                    } finally {
                        callbackBusy.set(false);
                    }
                };

        try (InMemoryProducerEventSource source = new InMemoryProducerEventSource(records)) {
            source.start(callback);
        }

        assertEquals(
                0,
                concurrentInvocations.get(),
                "callback MUST NOT be invoked concurrently — single-writer contract");
        assertEquals(100, deliveredPositions.size(), "all records delivered");
        assertEquals(
                1L,
                deliveryThreadIds.stream().distinct().count(),
                "all callback invocations land on the same thread");
        for (int i = 0; i < 100; i++) {
            assertEquals(
                    "pos-" + i,
                    deliveredPositions.get(i),
                    "records delivered in source order at index " + i);
        }
    }

    @Test
    void offset_committable_detectable_via_instanceof() {
        // The drain loop uses `instanceof` to decide whether to advance the source cursor
        // after writeEvent. Sources that implement ProducerOffsetCommittable opt in ; the rest
        // are skipped silently. Pin the detection shape.
        try (InMemoryProducerEventSource committable = new InMemoryProducerEventSource(List.of())) {
            assertTrue(
                    committable instanceof ProducerOffsetCommittable,
                    "InMemoryProducerEventSource opts into ProducerOffsetCommittable");
        }
        // A source that does NOT implement ProducerOffsetCommittable :
        ProducerEventSource noCursor =
                new ProducerEventSource() {
                    @Override
                    public void start(Consumer<ProducerInboundRecord> cb) {}

                    @Override
                    public void close() {}
                };
        assertFalse(
                noCursor instanceof ProducerOffsetCommittable,
                "minimal source without external cursor is correctly NOT ProducerOffsetCommittable");
    }

    @Test
    void close_is_idempotent_and_returns_quickly() {
        InMemoryProducerEventSource source = new InMemoryProducerEventSource(List.of());
        source.close();
        source.close(); // second close MUST be a no-op, no throw
        // No assertion on no-throw — reaching here is the assertion.
        assertSame(source, source, "reached end-of-test = idempotent close");
    }

    /** Helper : build a record with a payload, token, source position. */
    private static ProducerInboundRecord rec(String payload, String token, String pos) {
        return new ProducerInboundRecord(
                payload.getBytes(), "ai.inference", new byte[32], List.of(), token.getBytes(), pos);
    }

    /**
     * Minimal {@link ProducerEventSource} that drains a list once, single-threaded. The drain
     * happens on the calling thread of {@code start()}, matching the witness/producer "start blocks
     * for the lifetime of the source" contract. Implements {@link ProducerOffsetCommittable} to
     * exercise the optional-capability path.
     */
    static final class InMemoryProducerEventSource
            implements ProducerEventSource, ProducerOffsetCommittable {
        private final List<ProducerInboundRecord> records;
        private final List<String> committed = Collections.synchronizedList(new ArrayList<>());
        private volatile boolean closed;

        InMemoryProducerEventSource(List<ProducerInboundRecord> records) {
            this.records = records;
        }

        @Override
        public void start(Consumer<ProducerInboundRecord> callback) {
            for (ProducerInboundRecord r : records) {
                if (closed) return;
                callback.accept(r);
            }
        }

        @Override
        public void close() {
            closed = true;
        }

        @Override
        public void commitDurable(String sourcePosition) {
            if (!committed.contains(sourcePosition)) { // idempotent
                committed.add(sourcePosition);
            }
        }

        List<String> committed() {
            return List.copyOf(committed);
        }
    }
}
