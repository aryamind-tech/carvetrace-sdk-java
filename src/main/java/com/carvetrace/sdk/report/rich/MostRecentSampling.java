/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.report.rich;

import com.carvetrace.sdk.report.rich.ChainEventCursor.IndexedEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * CARVETRACE.V04.RICH_REPORTS Phase 3 — keep the last N events. Constant memory : a sliding window
 * of size N implemented as an ArrayDeque.
 */
public final class MostRecentSampling implements SamplingStrategy {

    private final int sampleSize;
    private final Deque<IndexedEvent> window;

    public MostRecentSampling(int sampleSize) {
        if (sampleSize < 0) throw new IllegalArgumentException("sampleSize must be >= 0");
        this.sampleSize = sampleSize;
        this.window = new ArrayDeque<>(sampleSize);
    }

    @Override
    public String wireName() {
        return "most_recent";
    }

    @Override
    public void offer(IndexedEvent event) {
        if (sampleSize == 0) return;
        if (window.size() == sampleSize) {
            window.pollFirst();
        }
        window.addLast(event);
    }

    @Override
    public List<IndexedEvent> select() {
        return new ArrayList<>(window);
    }
}
