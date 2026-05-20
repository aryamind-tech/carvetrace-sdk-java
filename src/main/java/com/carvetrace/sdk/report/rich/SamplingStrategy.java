/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.report.rich;

import com.carvetrace.sdk.report.rich.ChainEventCursor.IndexedEvent;
import java.util.List;

/**
 * CARVETRACE.V04.RICH_REPORTS Phase 3 — strategy for choosing which N events of a chain become the
 * {@code RepresentativeSample} attached to a rich report.
 *
 * <p>Three implementations ship today (3 separate classes per spec) :
 *
 * <ul>
 *   <li>{@link MostRecentSampling} — last N events in chain-seq order. Default.
 *   <li>{@link StratifiedSampling} — proportional-to-distribution by event_type with a 1-per-type
 *       floor (every type present in the chain gets at least one sample as long as {@code N >=
 *       distinct_type_count}). Floor rationale : auditor expects "at least one example of each
 *       decision category" ; pure proportional would drop rare types from the sample.
 *   <li>{@link SeededRandomSampling} — reservoir sampling (Vitter R) with a content-derived seed
 *       (SHA-256 of {@code chain_root || range_first_seq_LE8 || range_last_seq_LE8 ||
 *       strategy_name}). An auditor replaying with the same chain + range gets byte-identical
 *       sample selection.
 * </ul>
 *
 * <p><b>Implementation contract — single pass + bounded memory</b> : implementations are fed events
 * one-at-a-time via {@link #offer} during the chain walk. Implementations MUST NOT retain the full
 * chain in memory ; reservoir sampling and sliding windows are the expected patterns. {@link
 * #select} is called once at the end of the pass to produce the final sample list.
 *
 * <p>{@link #wireName} is the value written into {@code RepresentativeSample.sampling_strategy}.
 */
public interface SamplingStrategy {

    /** Wire string identifying this strategy in the proto field. */
    String wireName();

    /** Feed one event from the chain walk. Called in chain-seq ascending order. */
    void offer(IndexedEvent event);

    /** Produce the final sample list. Called once after the chain walk completes. */
    List<IndexedEvent> select();
}
