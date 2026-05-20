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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.event.EventHash;
import com.carvetrace.sdk.report.rich.ChainEventCursor.IndexedEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StratifiedSamplingTest {

    private static final byte[] SCHEMA_INFERENCE = fill32((byte) 0xA1);
    private static final byte[] SCHEMA_OVERSIGHT = fill32((byte) 0xB2);
    private static final byte[] SCHEMA_RARE = fill32((byte) 0xC3);

    @Test
    void proportional_with_floor_keeps_every_type_when_sample_size_at_least_type_count() {
        // 95 inference + 5 oversight events ; sampleSize = 10, type count = 2.
        // Pure proportional would give 9.5 inference + 0.5 oversight → 10 / 0. With floor :
        // 1 floor per type, then 8 remaining proportionally = 8 * 0.95 ≈ 7.6 → 8 inference,
        // 8 * 0.05 ≈ 0.4 → 0 oversight ; remainder distributed = 1 more inference.
        // Final : 1 (floor) + 8 (proportional) = 9 inference, 1 (floor) + 0 (proportional)
        // = 1 oversight. Total 10. Every type present is represented.
        StratifiedSampling s = new StratifiedSampling(10, fill32((byte) 0x00), 0L, 99L);
        for (int i = 0; i < 95; i++) {
            s.offer(new IndexedEvent(stubEvent(i, SCHEMA_INFERENCE), i));
        }
        for (int i = 95; i < 100; i++) {
            s.offer(new IndexedEvent(stubEvent(i, SCHEMA_OVERSIGHT), i));
        }
        List<IndexedEvent> sample = s.select();
        assertEquals(10, sample.size());
        Map<String, Long> perType = countByType(sample);
        assertTrue(
                perType.getOrDefault(hex(SCHEMA_OVERSIGHT), 0L) >= 1L,
                "floor must keep at least 1 sample of every type present");
        assertTrue(
                perType.getOrDefault(hex(SCHEMA_INFERENCE), 0L) >= 1L,
                "floor must keep at least 1 sample of every type present");
    }

    @Test
    void rare_type_preserved_via_floor_with_small_sample() {
        // The classic auditor-defensibility case : 99% / 1% distribution, sampleSize = 5,
        // type count = 2. Pure proportional would give 4.95 + 0.05 = 5 + 0 → rare type
        // disappears. Floor guarantees the rare type lands.
        StratifiedSampling s = new StratifiedSampling(5, fill32((byte) 0x11), 0L, 99L);
        for (int i = 0; i < 99; i++) {
            s.offer(new IndexedEvent(stubEvent(i, SCHEMA_INFERENCE), i));
        }
        s.offer(new IndexedEvent(stubEvent(99, SCHEMA_RARE), 99));
        List<IndexedEvent> sample = s.select();
        Map<String, Long> perType = countByType(sample);
        assertEquals(
                1L,
                (long) perType.getOrDefault(hex(SCHEMA_RARE), 0L),
                "rare type (1 event in 100) must be preserved by the floor");
        assertEquals(
                4L,
                (long) perType.getOrDefault(hex(SCHEMA_INFERENCE), 0L),
                "remaining 4 slots fill from the common type");
    }

    @Test
    void pure_proportional_when_sample_size_less_than_type_count() {
        // sampleSize = 2, type count = 3 — floor impossible, falls back to proportional.
        StratifiedSampling s = new StratifiedSampling(2, fill32((byte) 0x22), 0L, 9L);
        for (int i = 0; i < 5; i++) s.offer(new IndexedEvent(stubEvent(i, SCHEMA_INFERENCE), i));
        for (int i = 5; i < 8; i++) s.offer(new IndexedEvent(stubEvent(i, SCHEMA_OVERSIGHT), i));
        for (int i = 8; i < 10; i++) s.offer(new IndexedEvent(stubEvent(i, SCHEMA_RARE), i));
        List<IndexedEvent> sample = s.select();
        assertEquals(
                2,
                sample.size(),
                "sample size 2 ; at least one type may legitimately be absent (no floor)");
    }

    @Test
    void empty_chain_yields_empty_sample() {
        StratifiedSampling s = new StratifiedSampling(10, fill32((byte) 0x00), 0L, 0L);
        assertTrue(s.select().isEmpty());
    }

    private static Map<String, Long> countByType(List<IndexedEvent> sample) {
        Map<String, Long> out = new HashMap<>();
        for (IndexedEvent ev : sample) {
            String key = hex(ev.event().schemaHash());
            out.merge(key, 1L, Long::sum);
        }
        return out;
    }

    private static String hex(byte[] in) {
        return java.util.HexFormat.of().formatHex(in);
    }

    private static CarveEvent stubEvent(int seq, byte[] schemaHash) {
        return new CarveEvent(
                new EventHash(fill32((byte) (seq & 0xFF))),
                EventHash.GENESIS,
                1_700_000_000_000L + seq,
                schemaHash,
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
