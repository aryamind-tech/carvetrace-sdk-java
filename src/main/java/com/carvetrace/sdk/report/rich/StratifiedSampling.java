/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.report.rich;

import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.sdk.report.rich.ChainEventCursor.IndexedEvent;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CARVETRACE.V04.RICH_REPORTS Phase 3 — proportional-to-distribution by event_type with a
 * 1-per-type floor.
 *
 * <p><b>Strategy</b> : per-type reservoir of size {@code sampleSize} (bounded memory : O(K *
 * sampleSize) where K = distinct type count, NOT O(N) over chain length). During the chain walk
 * each event lands in its type's reservoir via Vitter R. At {@link #select} time the per-type
 * allocations are computed :
 *
 * <ul>
 *   <li>Floor first : if {@code sampleSize >= K}, each type with at least one event gets at least 1
 *       slot.
 *   <li>Remaining slots distributed proportionally : type i gets {@code round((count_i / total) *
 *       (sampleSize - K))}.
 *   <li>Floor is dropped (proportional only) when {@code sampleSize < K} — every slot is
 *       proportional, rare types may legitimately be absent.
 * </ul>
 *
 * <p><b>Why floor by default</b> : an auditor reading the sample expects at least one example of
 * each decision category in the chain. Pure proportional sampling drops rare types from a small
 * sample (e.g. sampleSize=5 + 95%/5% distribution → 0 rare-type samples). Floor preserves the "you
 * sampled across all decision categories" defensibility property at the cost of slightly
 * over-representing rare types. Documented in {@code SHIP_RICH_REPORTS.md}.
 *
 * <p>Reservoir per stratum is content-seeded the same way as {@link SeededRandomSampling} so
 * stratified results are also reproducible.
 */
public final class StratifiedSampling implements SamplingStrategy {

    private final int sampleSize;
    private final byte[] chainRoot;
    private final long rangeFirstSeq;
    private final long rangeLastSeq;

    // Per-type Vitter R reservoirs ; LinkedHashMap preserves first-seen ordering for deterministic
    // floor allocation when multiple types tie.
    private final Map<String, SeededRandomSampling> perTypeReservoir = new LinkedHashMap<>();
    private final Map<String, Long> perTypeCount = new LinkedHashMap<>();

    public StratifiedSampling(
            int sampleSize, byte[] chainRoot, long rangeFirstSeq, long rangeLastSeq) {
        if (sampleSize < 0) throw new IllegalArgumentException("sampleSize must be >= 0");
        this.sampleSize = sampleSize;
        this.chainRoot = chainRoot == null ? new byte[0] : chainRoot.clone();
        this.rangeFirstSeq = rangeFirstSeq;
        this.rangeLastSeq = rangeLastSeq;
    }

    @Override
    public String wireName() {
        return "stratified";
    }

    @Override
    public void offer(IndexedEvent event) {
        if (sampleSize == 0) return;
        String typeKey = eventTypeKey(event.event());
        // Bounded per-type reservoir : at most sampleSize per type (the floor case is at most 1
        // per type ; the proportional case is bounded by the type's allocation which is <=
        // sampleSize). Allocating sampleSize per reservoir is the simple upper bound that still
        // gives O(K * sampleSize) memory.
        perTypeReservoir
                .computeIfAbsent(
                        typeKey,
                        k ->
                                new SeededRandomSampling(
                                        sampleSize, chainRoot, rangeFirstSeq, rangeLastSeq))
                .offer(event);
        perTypeCount.merge(typeKey, 1L, Long::sum);
    }

    @Override
    public List<IndexedEvent> select() {
        if (perTypeReservoir.isEmpty() || sampleSize == 0) return List.of();
        int k = perTypeReservoir.size();
        long total = perTypeCount.values().stream().mapToLong(Long::longValue).sum();
        Map<String, Integer> allocations = new LinkedHashMap<>();

        if (sampleSize < k) {
            // Pure proportional ; sampleSize < distinct types → no floor possible. Allocate by
            // proportion, distribute leftover by largest remainder.
            allocateProportional(allocations, total, sampleSize);
        } else {
            // Floor : 1 per type, then distribute the remainder proportionally.
            for (String t : perTypeReservoir.keySet()) allocations.put(t, 1);
            int remainder = sampleSize - k;
            if (remainder > 0) {
                allocateProportional(allocations, total, remainder);
            }
        }

        List<IndexedEvent> out = new ArrayList<>(sampleSize);
        for (Map.Entry<String, SeededRandomSampling> e : perTypeReservoir.entrySet()) {
            int alloc = allocations.getOrDefault(e.getKey(), 0);
            if (alloc <= 0) continue;
            List<IndexedEvent> typeSample = e.getValue().select();
            for (int i = 0; i < Math.min(alloc, typeSample.size()); i++) {
                out.add(typeSample.get(i));
            }
        }
        return out;
    }

    /** Add proportional allocations on top of any existing floor entries. */
    private void allocateProportional(Map<String, Integer> allocations, long total, int slots) {
        if (total == 0 || slots == 0) return;
        // First pass : floor division ; track remainders.
        Map<String, Double> remainders = new LinkedHashMap<>();
        int allocated = 0;
        for (Map.Entry<String, Long> e : perTypeCount.entrySet()) {
            double share = ((double) e.getValue() / (double) total) * (double) slots;
            int floor = (int) Math.floor(share);
            allocations.merge(e.getKey(), floor, Integer::sum);
            remainders.put(e.getKey(), share - floor);
            allocated += floor;
        }
        // Distribute leftover slots to types with the largest fractional remainder.
        int leftover = slots - allocated;
        if (leftover > 0) {
            remainders.entrySet().stream()
                    .sorted(
                            (a, b) -> {
                                int cmp = Double.compare(b.getValue(), a.getValue());
                                if (cmp != 0) return cmp;
                                // Tie-break by insertion order (LinkedHashMap iteration) — fully
                                // deterministic.
                                return 0;
                            })
                    .limit(leftover)
                    .forEach(e -> allocations.merge(e.getKey(), 1, Integer::sum));
        }
    }

    /**
     * Key by event_type discriminator. CarveEvent doesn't carry a string event_type field today
     * (the discriminator is the 32-byte schema_hash) ; we hex-encode the schema_hash as the
     * stratification key. The renderer side maps schema_hash → human-readable event_type via {@code
     * PayloadDecoderRegistry}.
     */
    private static String eventTypeKey(CarveEvent e) {
        byte[] sh = e.schemaHash();
        return sh == null || sh.length == 0 ? "" : HexFormat.of().formatHex(sh);
    }
}
