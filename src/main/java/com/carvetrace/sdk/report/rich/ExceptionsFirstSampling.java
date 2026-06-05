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
import java.util.Set;

/**
 * CARVETRACE.LAW_INDEPENDENCE Phase D2 — exception-preserving sampling for the per-decision
 * evidence report.
 *
 * <p>The honest contract for a regulator-facing evidence sample : the cases that <i>matter</i> —
 * overridden decisions, escalated decisions, decisions with no bound human oversight — must
 * <b>never</b> be sampled out by a "last N" strategy that happens to land on a quiet window. This
 * strategy retains <i>every</i> event whose hex-encoded hash appears in {@code exceptionHashes}
 * (the chain-level pre-pass identifies these by decoding {@code HumanOversightEvent.action} +
 * presence/absence of an inference binding) and fills the remaining sample budget with a sliding
 * window of most-recent events that aren't already in the exception set.
 *
 * <p>Wire string : {@code "exceptions_first"} — recorded in {@link
 * com.carvetrace.protocol.report.proto.RepresentativeSample#getSamplingStrategy()} so a regulator
 * replaying the report can see exactly which strategy produced this sample.
 *
 * <p>Bounded memory : {@code exceptions} list grows with exception count ; sliding window stays at
 * {@code sampleSize}. For a chain with N exceptions, the sample emits min(N + sliding, ∞) events ;
 * the caller is responsible for clamping {@code sampleSize} sensibly. This deliberately lets the
 * sample grow past {@code sampleSize} when many exceptions are present — exceptions are the whole
 * point of the regulator-facing surface ; clipping them to fit a fixed budget would defeat the
 * strategy.
 */
public final class ExceptionsFirstSampling implements SamplingStrategy {

    private final int routineBudget;
    private final Set<String> exceptionHashes;
    private final List<IndexedEvent> exceptions = new ArrayList<>();
    private final Deque<IndexedEvent> routineWindow;

    /**
     * @param routineBudget sample size for the routine (non-exception) sliding window. The final
     *     sample size will be {@code exceptionsObserved + min(routineBudget, routineObserved)}.
     * @param exceptionHashes hex-encoded chain hashes of events to always retain. The chain-level
     *     pre-pass computes this set by decoding HumanOversightEvent payloads and matching:
     *     <ul>
     *       <li>action ∈ {OVERRIDE, ESCALATE} — the bound inference's hash;
     *       <li>action present but inference_event_hash empty / dangling — the oversight's own hash
     *           (presence-without-binding GAP).
     *     </ul>
     */
    public ExceptionsFirstSampling(int routineBudget, Set<String> exceptionHashes) {
        if (routineBudget < 0) throw new IllegalArgumentException("routineBudget must be >= 0");
        this.routineBudget = routineBudget;
        this.exceptionHashes = exceptionHashes == null ? Set.of() : Set.copyOf(exceptionHashes);
        this.routineWindow = new ArrayDeque<>(routineBudget + 1);
    }

    @Override
    public String wireName() {
        return "exceptions_first";
    }

    @Override
    public void offer(IndexedEvent event) {
        String hex = hex(event.event().hash().toByteArray());
        if (exceptionHashes.contains(hex)) {
            exceptions.add(event);
            return;
        }
        if (routineBudget == 0) return;
        if (routineWindow.size() == routineBudget) {
            routineWindow.pollFirst();
        }
        routineWindow.addLast(event);
    }

    @Override
    public List<IndexedEvent> select() {
        List<IndexedEvent> out = new ArrayList<>(exceptions.size() + routineWindow.size());
        // Exceptions in chain-seq order ; routine after, also in chain-seq order. The renderer
        // re-orders for display ; the proto's `samples` field is a transparent list.
        out.addAll(exceptions);
        out.addAll(routineWindow);
        // Sort by chain-seq for downstream determinism / readability.
        out.sort((a, b) -> Long.compare(a.chainSeq(), b.chainSeq()));
        return out;
    }

    /** Number of routine slots reserved. Tests use this to compute expected sample-size bounds. */
    public int routineBudget() {
        return routineBudget;
    }

    /** Returns the new size of the exception list each {@code offer} call may grow. */
    public int observedExceptionCount() {
        return exceptions.size();
    }

    private static final java.util.HexFormat HEX = java.util.HexFormat.of();

    private static String hex(byte[] b) {
        return HEX.formatHex(b);
    }
}
