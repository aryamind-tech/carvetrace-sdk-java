/*
 * Copyright (c) 2026 Aryamind SARL
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 */
package com.carvetrace.sdk.report.rich;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.event.EventHash;
import com.carvetrace.sdk.report.rich.ChainEventCursor.IndexedEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SeededRandomSamplingTest {

    @Test
    void reproducibility_same_seed_same_sample() {
        // Operator-mandated guarantee : two independent passes with the same chain_root + range
        // produce byte-identical sample selections. This is what makes seeded_random defensible
        // to an auditor (they can replay and verify).
        List<IndexedEvent> events = sampleEvents(200);
        byte[] chainRoot = fill32((byte) 0xAB);
        long fromSeq = 0L;
        long toSeq = 199L;

        SeededRandomSampling a = new SeededRandomSampling(20, chainRoot, fromSeq, toSeq);
        SeededRandomSampling b = new SeededRandomSampling(20, chainRoot, fromSeq, toSeq);
        for (IndexedEvent ev : events) {
            a.offer(ev);
            b.offer(ev);
        }
        List<IndexedEvent> sampleA = a.select();
        List<IndexedEvent> sampleB = b.select();
        assertEquals(20, sampleA.size());
        assertEquals(20, sampleB.size());
        for (int i = 0; i < sampleA.size(); i++) {
            assertEquals(
                    sampleA.get(i).chainSeq(),
                    sampleB.get(i).chainSeq(),
                    "two passes with the same seed must yield the same sample at every index");
        }
    }

    @Test
    void different_chain_root_yields_different_sample() {
        List<IndexedEvent> events = sampleEvents(200);
        SeededRandomSampling a = new SeededRandomSampling(20, fill32((byte) 0x01), 0L, 199L);
        SeededRandomSampling b = new SeededRandomSampling(20, fill32((byte) 0x02), 0L, 199L);
        for (IndexedEvent ev : events) {
            a.offer(ev);
            b.offer(ev);
        }
        // A different chain_root must shift the seed, which shifts the reservoir replacement
        // decisions — sample sets MUST differ on at least one slot (probability of identity is
        // astronomically small).
        List<Long> seqsA = a.select().stream().map(IndexedEvent::chainSeq).toList();
        List<Long> seqsB = b.select().stream().map(IndexedEvent::chainSeq).toList();
        assertNotEquals(
                seqsA,
                seqsB,
                "different chain_root must produce a different sample (seed sensitivity)");
    }

    @Test
    void seed_derivation_deterministic_under_litte_endian_int64() {
        long seed1 = SeededRandomSampling.deriveSeed(fill32((byte) 0xAA), 1_000L, 2_000L);
        long seed2 = SeededRandomSampling.deriveSeed(fill32((byte) 0xAA), 1_000L, 2_000L);
        assertEquals(seed1, seed2, "seed derivation must be deterministic");

        long seed3 = SeededRandomSampling.deriveSeed(fill32((byte) 0xAA), 2_000L, 1_000L);
        assertNotEquals(
                seed1,
                seed3,
                "swapping range bounds must change the seed (range ordering is part of identity)");
    }

    @Test
    void chain_shorter_than_sample_size_returns_all_events() {
        List<IndexedEvent> events = sampleEvents(5);
        SeededRandomSampling a = new SeededRandomSampling(20, fill32((byte) 0x01), 0L, 4L);
        for (IndexedEvent ev : events) a.offer(ev);
        List<IndexedEvent> sample = a.select();
        assertEquals(5, sample.size(), "sample size capped by available events");
        assertTrue(
                sample.stream().mapToLong(IndexedEvent::chainSeq).distinct().count() == 5,
                "all five distinct events appear in the sample");
    }

    private static List<IndexedEvent> sampleEvents(int n) {
        List<IndexedEvent> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            CarveEvent ev = stubEvent(i);
            out.add(new IndexedEvent(ev, i));
        }
        return out;
    }

    private static CarveEvent stubEvent(int seq) {
        return new CarveEvent(
                new EventHash(fill32((byte) (seq & 0xFF))),
                EventHash.GENESIS,
                1_700_000_000_000L + seq,
                fill32((byte) 0x10),
                fill32((byte) 0x42),
                new byte[] {(byte) seq},
                new byte[64],
                List.of());
    }

    private static byte[] fill32(byte b) {
        byte[] out = new byte[32];
        java.util.Arrays.fill(out, b);
        return out;
    }
}
