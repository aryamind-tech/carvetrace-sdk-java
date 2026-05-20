/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.report.rich;

import com.carvetrace.sdk.report.rich.ChainEventCursor.IndexedEvent;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * CARVETRACE.V04.RICH_REPORTS Phase 3 — Vitter's reservoir-sampling algorithm R, seeded from
 * content. The seed is {@code SHA-256(chain_root || range_first_seq_LE8 || range_last_seq_LE8 ||
 * "seeded_random")} so an auditor who re-runs the report on the same chain over the same range gets
 * byte-identical sample selection — the key auditability property.
 *
 * <p>Memory : O(sampleSize). Each event is offered once ; reservoir replacement happens with
 * probability {@code sampleSize / n} on the n-th event.
 *
 * <p><b>Reproducibility property</b> : two independent passes constructed with the same {@code
 * chainRoot}, {@code rangeFirstSeq}, {@code rangeLastSeq} produce the same sample. Tested in {@code
 * SeededRandomSamplingTest.reproducibility_same_seed_same_sample}.
 */
public final class SeededRandomSampling implements SamplingStrategy {

    private final int sampleSize;
    private final Random rng;
    private final List<IndexedEvent> reservoir;
    private long seen;

    public SeededRandomSampling(
            int sampleSize, byte[] chainRoot, long rangeFirstSeq, long rangeLastSeq) {
        if (sampleSize < 0) throw new IllegalArgumentException("sampleSize must be >= 0");
        this.sampleSize = sampleSize;
        this.reservoir = new ArrayList<>(sampleSize);
        long seed = deriveSeed(chainRoot, rangeFirstSeq, rangeLastSeq);
        this.rng = new Random(seed);
    }

    @Override
    public String wireName() {
        return "seeded_random";
    }

    @Override
    public void offer(IndexedEvent event) {
        if (sampleSize == 0) return;
        if (reservoir.size() < sampleSize) {
            reservoir.add(event);
        } else {
            // Vitter R : replace at index j with probability sampleSize / (seen+1) ; j drawn
            // uniformly from [0, seen].
            long j = (rng.nextLong() & Long.MAX_VALUE) % (seen + 1);
            if (j < sampleSize) {
                reservoir.set((int) j, event);
            }
        }
        seen++;
    }

    @Override
    public List<IndexedEvent> select() {
        return new ArrayList<>(reservoir);
    }

    /**
     * Derive the 64-bit Random seed from chain content. Reproducible : same inputs → same seed.
     * SHA-256 inputs : chainRoot || rangeFirstSeq (LE int64) || rangeLastSeq (LE int64) ||
     * "seeded_random" (UTF-8). The first 8 bytes of the digest are interpreted as a little-endian
     * long.
     */
    static long deriveSeed(byte[] chainRoot, long rangeFirstSeq, long rangeLastSeq) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(chainRoot == null ? new byte[0] : chainRoot);
            ByteBuffer bb = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
            bb.putLong(rangeFirstSeq).putLong(rangeLastSeq);
            md.update(bb.array());
            md.update("seeded_random".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] digest = md.digest();
            return ByteBuffer.wrap(digest, 0, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
