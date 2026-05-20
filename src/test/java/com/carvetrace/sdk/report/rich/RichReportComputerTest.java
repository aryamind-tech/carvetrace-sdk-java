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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.event.EventHash;
import com.carvetrace.protocol.report.proto.TsaAnchor;
import com.carvetrace.sdk.pii.IdentityPseudonymizer;
import com.carvetrace.sdk.report.decoder.PayloadDecoderService;
import com.carvetrace.sdk.report.decoder.PrivacyMode;
import com.carvetrace.sdk.report.rich.ChainEventCursor.IndexedEvent;
import com.google.protobuf.ByteString;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RichReportComputerTest {

    private static final byte[] SCHEMA_INFERENCE = fill32((byte) 0xA1);
    private static final byte[] SCHEMA_OVERSIGHT = fill32((byte) 0xB2);

    @Test
    void counts_by_event_type_full_chain_accurate_no_decode_overhead() {
        // 90 inference + 10 oversight envelope-level events. counts_by_event_type must reflect
        // the full chain regardless of sample size.
        ChainEventCursor cursor =
                cursorOver(
                        repeat(stubEvent(0, SCHEMA_INFERENCE), 90),
                        repeat(stubEvent(0, SCHEMA_OVERSIGHT), 10));
        RichReportComputer.RichLayer layer =
                RichReportComputer.compute(
                        cursor,
                        PayloadDecoderService.withDefaults(),
                        IdentityPseudonymizer.INSTANCE,
                        PrivacyMode.INTERNAL,
                        new MostRecentSampling(5),
                        new RichReportComputer.EventClassification(
                                Set.of(hex(SCHEMA_OVERSIGHT)), Set.of(hex(SCHEMA_INFERENCE))),
                        List.of(),
                        "daily",
                        false);
        assertEquals(100L, layer.operationalSummary().getTotalEvents());
        long inferenceCount =
                layer.operationalSummary().getCountsByEventTypeList().stream()
                        .filter(e -> e.getEventType().equals(hex(SCHEMA_INFERENCE)))
                        .mapToLong(e -> e.getCount())
                        .sum();
        long oversightCount =
                layer.operationalSummary().getCountsByEventTypeList().stream()
                        .filter(e -> e.getEventType().equals(hex(SCHEMA_OVERSIGHT)))
                        .mapToLong(e -> e.getCount())
                        .sum();
        assertEquals(90L, inferenceCount);
        assertEquals(10L, oversightCount);
    }

    @Test
    void oversight_coverage_rate_from_envelope_classification() {
        // 80 inference + 20 oversight → coverage rate = 20/80 = 0.25.
        // decisions_without_oversight risk indicator = 80 - 20 = 60.
        ChainEventCursor cursor =
                cursorOver(
                        repeat(stubEvent(0, SCHEMA_INFERENCE), 80),
                        repeat(stubEvent(0, SCHEMA_OVERSIGHT), 20));
        RichReportComputer.RichLayer layer =
                RichReportComputer.compute(
                        cursor,
                        PayloadDecoderService.withDefaults(),
                        IdentityPseudonymizer.INSTANCE,
                        PrivacyMode.INTERNAL,
                        new MostRecentSampling(0),
                        new RichReportComputer.EventClassification(
                                Set.of(hex(SCHEMA_OVERSIGHT)), Set.of(hex(SCHEMA_INFERENCE))),
                        List.of(),
                        "daily",
                        false);
        assertEquals(0.25, layer.operationalSummary().getOversightCoverageRate(), 1e-9);
        var risk =
                layer.operationalSummary().getRiskIndicatorsList().stream()
                        .filter(r -> r.getIndicatorType().equals("decisions_without_oversight"))
                        .findFirst()
                        .orElseThrow();
        assertEquals(60L, risk.getCount());
    }

    @Test
    void tsa_coverage_fraction_with_anchor_subset_of_range() {
        // 10 events seq 0..9 ; one anchor covering seq 0..4 only → coverage_fraction = 0.5.
        List<IndexedEvent> events = new ArrayList<>();
        for (int i = 0; i < 10; i++)
            events.add(new IndexedEvent(stubEvent(i, SCHEMA_INFERENCE), i));
        ChainEventCursor cursor = cursorOver(events);
        TsaAnchor anchor =
                TsaAnchor.newBuilder()
                        .setAnchorTimeHlc(1_700_000_000_500L)
                        .setChainHeadAtAnchor(ByteString.copyFrom(fill32((byte) 0x55)))
                        .setTsaTokenDer(ByteString.copyFrom(new byte[64]))
                        .setTsaProvider("DigiCert")
                        .setCoversChainSeqFrom(0L)
                        .setCoversChainSeqTo(4L)
                        .build();
        RichReportComputer.RichLayer layer =
                RichReportComputer.compute(
                        cursor,
                        PayloadDecoderService.withDefaults(),
                        IdentityPseudonymizer.INSTANCE,
                        PrivacyMode.INTERNAL,
                        new MostRecentSampling(0),
                        RichReportComputer.EventClassification.empty(),
                        List.of(anchor),
                        "daily",
                        false);
        assertEquals(0.5, layer.tsaCoverage().getCoverageFraction(), 1e-9);
        assertEquals(1, layer.tsaCoverage().getAnchorCount());
        assertEquals("daily", layer.tsaCoverage().getCadence());
    }

    @Test
    void tsa_coverage_legacy_anchor_with_zero_bounds_treated_as_full_coverage() {
        // Legacy v0.3 anchor : covers_chain_seq_from = 0 AND covers_chain_seq_to = 0.
        // Convention from TSA_CADENCE Phase 6 : implicit full coverage.
        List<IndexedEvent> events = new ArrayList<>();
        for (int i = 0; i < 5; i++) events.add(new IndexedEvent(stubEvent(i, SCHEMA_INFERENCE), i));
        TsaAnchor legacy =
                TsaAnchor.newBuilder()
                        .setAnchorTimeHlc(1_700_000_000_000L)
                        .setChainHeadAtAnchor(ByteString.copyFrom(fill32((byte) 0xAA)))
                        .setTsaTokenDer(ByteString.copyFrom(new byte[64]))
                        .setTsaProvider("DigiCert")
                        .build();
        RichReportComputer.RichLayer layer =
                RichReportComputer.compute(
                        cursorOver(events),
                        PayloadDecoderService.withDefaults(),
                        IdentityPseudonymizer.INSTANCE,
                        PrivacyMode.INTERNAL,
                        new MostRecentSampling(0),
                        RichReportComputer.EventClassification.empty(),
                        List.of(legacy),
                        "on_report_only",
                        true);
        assertEquals(1.0, layer.tsaCoverage().getCoverageFraction(), 1e-9);
        assertTrue(layer.tsaCoverage().getReAnchorTriggered());
    }

    @Test
    void single_pass_only_iterates_chain_once() {
        // The cursor counts how many times next() / hasNext() is called. compute() MUST visit
        // each event exactly once.
        CountingCursor cursor =
                new CountingCursor(
                        List.of(
                                new IndexedEvent(stubEvent(0, SCHEMA_INFERENCE), 0),
                                new IndexedEvent(stubEvent(1, SCHEMA_INFERENCE), 1),
                                new IndexedEvent(stubEvent(2, SCHEMA_OVERSIGHT), 2)));
        RichReportComputer.compute(
                cursor,
                PayloadDecoderService.withDefaults(),
                IdentityPseudonymizer.INSTANCE,
                PrivacyMode.INTERNAL,
                new MostRecentSampling(2),
                RichReportComputer.EventClassification.empty(),
                List.of(),
                "daily",
                false);
        assertEquals(
                3,
                cursor.nextCount,
                "compute MUST iterate the chain exactly once (one next() per event)");
    }

    @Test
    void privacy_mode_wire_value_round_trips() {
        for (PrivacyMode m : PrivacyMode.values()) {
            String wire = RichReportComputer.privacyModeWireValue(m);
            assertNotNull(wire);
            assertEquals(m.name().toLowerCase(java.util.Locale.ROOT), wire);
        }
    }

    private static List<CarveEvent> repeat(CarveEvent template, int n) {
        List<CarveEvent> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(template);
        return out;
    }

    @SafeVarargs
    private static ChainEventCursor cursorOver(List<? extends Object>... lists) {
        List<IndexedEvent> all = new ArrayList<>();
        long seq = 0;
        for (List<? extends Object> list : lists) {
            for (Object o : list) {
                if (o instanceof IndexedEvent ie) {
                    all.add(ie);
                } else if (o instanceof CarveEvent ev) {
                    all.add(new IndexedEvent(ev, seq));
                }
                seq++;
            }
        }
        return new SimpleCursor(all);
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

    private record SimpleCursor(List<IndexedEvent> events) implements ChainEventCursor {
        @Override
        public Iterator<IndexedEvent> iterator() {
            return events.iterator();
        }
    }

    private static final class CountingCursor implements ChainEventCursor {
        final List<IndexedEvent> events;
        int nextCount = 0;

        CountingCursor(List<IndexedEvent> events) {
            this.events = events;
        }

        @Override
        public Iterator<IndexedEvent> iterator() {
            Iterator<IndexedEvent> base = events.iterator();
            return new Iterator<>() {
                @Override
                public boolean hasNext() {
                    return base.hasNext();
                }

                @Override
                public IndexedEvent next() {
                    nextCount++;
                    return base.next();
                }
            };
        }
    }
}
