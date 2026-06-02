/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.report.rich;

import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.report.proto.Actor;
import com.carvetrace.protocol.report.proto.Decision;
import com.carvetrace.protocol.report.proto.HumanOversight;
import com.carvetrace.protocol.report.proto.OperationalSummary;
import com.carvetrace.protocol.report.proto.References;
import com.carvetrace.protocol.report.proto.RepresentativeSample;
import com.carvetrace.protocol.report.proto.Subject;
import com.carvetrace.protocol.report.proto.TsaAnchor;
import com.carvetrace.protocol.report.proto.TsaCoverage;
import com.carvetrace.sdk.pii.Pseudonymizer;
import com.carvetrace.sdk.report.decoder.DecodedDecisionRecord;
import com.carvetrace.sdk.report.decoder.PayloadDecoderService;
import com.carvetrace.sdk.report.decoder.PrivacyMode;
import com.carvetrace.sdk.report.rich.ChainEventCursor.IndexedEvent;
import com.google.protobuf.ByteString;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * CARVETRACE.V04.RICH_REPORTS Phase 3 — chain-aware (but storage-agnostic) compute layer that
 * produces the Phase 2 proto messages {@link OperationalSummary}, {@link RepresentativeSample}, and
 * {@link TsaCoverage} from a single forward pass over a {@link ChainEventCursor}.
 *
 * <p><b>Architecture note — Path B</b> : this class lives in {@code carvetrace-verify} alongside
 * the verifier + builder code, but takes its chain access through the {@link ChainEventCursor} SPI.
 * The verify module retains its chain-free invariant : no RocksDB / file / JDBC dependency. The
 * cursor implementation lives in the module that owns the storage backend (today {@code
 * carvetrace-cli} for the RocksDB-backed CLI). See the Phase 3 design discussion in {@code
 * SHIP_RICH_REPORTS.md}.
 *
 * <p><b>Single-pass + bounded memory</b> : one cursor iteration. Counters accumulate as we go ; the
 * sampling strategy ingests each event (bounded memory per strategy — reservoir / sliding window).
 * Payload decoding happens ONLY for the events the strategy retains in its final {@link
 * SamplingStrategy#select} list — not for every event in the chain. The performance model is
 * documented in {@code SHIP_RICH_REPORTS.md} : a 100k-event chain pays the decode cost only for the
 * sampleSize events (typically 20) instead of all 100k.
 *
 * <p><b>Summary field accuracy</b> (operator-confirmed decode-only-sampled model) :
 *
 * <ul>
 *   <li>{@code total_events}, {@code counts_by_event_type} — full-chain accurate from envelope
 *       {@code schema_hash}.
 *   <li>{@code model_distribution}, {@code outcome_distribution} — DECODED SAMPLE only.
 *       Sample-biased ; documented v0.4 limitation.
 *   <li>{@code oversight_coverage_rate} — approximated from envelope-level counts using the
 *       caller-supplied {@link EventClassification} (oversight schema-hashes vs inference
 *       schema-hashes). Does not validate that an oversight event references an event inside the
 *       period — defensible as a coverage-rate proxy.
 *   <li>{@code risk_indicators} — basic only in v0.4 : {@code decisions_without_oversight}. Sample
 *       hashes drawn from the DECODED SAMPLE (the chain isn't kept in memory). Up to {@link
 *       #MAX_RISK_SAMPLES} hashes per indicator.
 * </ul>
 */
public final class RichReportComputer {

    /** Operator Q6 decision : 5 sample hashes per risk indicator, hardcoded. */
    public static final int MAX_RISK_SAMPLES = 5;

    private static final HexFormat HEX = HexFormat.of();

    private RichReportComputer() {}

    /**
     * Caller-supplied classification of envelope schema_hashes into "oversight-class" and
     * "inference-class" buckets. Used by {@link #compute} to derive the {@code
     * oversight_coverage_rate} and the {@code decisions_without_oversight} risk indicator without
     * decoding every event payload.
     *
     * <p>Schema-agnostic by design — callers may supply their own hashes for non-standard lifecycle
     * types. The canonical AI Act framing (HUMAN_OVERSIGHT numerator, AI_INFERENCE denominator) is
     * available via the {@link #aiActStandard()} convenience factory ; route all standard callers
     * through it to keep the four read-time pipelines (HTTP audit, CLI coverage-report, bundle
     * export, dashboard) tied to a single definition — the copy-paste of this construction at four
     * sites had caused the oversight-coverage-rate bug shipped pre-2026-05-25 where one site
     * silently picked BIOMETRIC_MATCH instead of AI_INFERENCE.
     */
    public record EventClassification(
            Set<String> oversightSchemaHashHex, Set<String> inferenceSchemaHashHex) {

        private static final java.util.HexFormat HEX = java.util.HexFormat.of();

        public EventClassification {
            oversightSchemaHashHex =
                    oversightSchemaHashHex == null ? Set.of() : Set.copyOf(oversightSchemaHashHex);
            inferenceSchemaHashHex =
                    inferenceSchemaHashHex == null ? Set.of() : Set.copyOf(inferenceSchemaHashHex);
        }

        public static EventClassification empty() {
            return new EventClassification(Set.of(), Set.of());
        }

        /**
         * Canonical AI Act framing : {@code oversight = HUMAN_OVERSIGHT}, {@code inference =
         * AI_INFERENCE}. Single source of truth — replaces four copy-pasted inline constructions
         * across HTTP audit, CLI coverage-report, bundle export, and dashboard service.
         */
        public static EventClassification aiActStandard() {
            return new EventClassification(
                    Set.of(
                            HEX.formatHex(
                                    com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes
                                            .HUMAN_OVERSIGHT)),
                    Set.of(
                            HEX.formatHex(
                                    com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes
                                            .AI_INFERENCE)));
        }
    }

    /**
     * Bundle of Phase 2 proto messages produced by one call to {@link #compute}. The caller
     * assembles these into the final {@code AiEvidenceCoverageReport} / {@code
     * AiDecisionAuditReport} via the corresponding builder's pass-through setters.
     */
    public record RichLayer(
            OperationalSummary operationalSummary,
            RepresentativeSample representativeSample,
            TsaCoverage tsaCoverage,
            String privacyMode) {}

    /**
     * Single-pass compute. Iterates {@code cursor} once.
     *
     * @param cursor chain walk in chain-seq ascending order
     * @param decoder Phase 1 decoder service (decodes sampled events to the consensus format)
     * @param pseudonymizer audience-scoped pseudonymizer matched to {@code privacyMode}
     * @param privacyMode mode declared at report time ; recorded in {@link RichLayer#privacyMode()}
     * @param strategy sampling strategy (instance is consumed ; do not reuse for two reports)
     * @param classification caller-supplied oversight / inference schema-hash classification (see
     *     {@link EventClassification})
     * @param anchors TSA anchors covering the chain — used for {@link TsaCoverage} computation
     * @param cadence configured TSA cadence ; recorded in {@code tsa_coverage.cadence}
     * @param reAnchorTriggered whether the builder triggered a safety-net re-anchor at report time
     *     (caller knows ; this is just a pass-through field)
     */
    public static RichLayer compute(
            ChainEventCursor cursor,
            PayloadDecoderService decoder,
            Pseudonymizer pseudonymizer,
            PrivacyMode privacyMode,
            SamplingStrategy strategy,
            EventClassification classification,
            List<TsaAnchor> anchors,
            String cadence,
            boolean reAnchorTriggered) {
        Objects.requireNonNull(cursor, "cursor");
        Objects.requireNonNull(decoder, "decoder");
        Objects.requireNonNull(pseudonymizer, "pseudonymizer");
        Objects.requireNonNull(privacyMode, "privacyMode");
        Objects.requireNonNull(strategy, "strategy");
        Objects.requireNonNull(classification, "classification");
        Objects.requireNonNull(anchors, "anchors");
        Objects.requireNonNull(cadence, "cadence");

        // Envelope-level accumulators ; built over the FULL chain walk.
        Map<String, Long> countsByEventTypeKey = new LinkedHashMap<>();
        long totalEvents = 0L;
        List<EventCoverageRecord> coverageInputs = new ArrayList<>();

        // Single pass.
        for (IndexedEvent ev : cursor) {
            totalEvents++;
            String typeKey = schemaHashHex(ev.event());
            countsByEventTypeKey.merge(typeKey, 1L, Long::sum);
            coverageInputs.add(new EventCoverageRecord(ev.chainSeq(), ev.event().hlc()));
            strategy.offer(ev);
        }

        // Sample selection + decode-only-sampled.
        List<IndexedEvent> samples = strategy.select();
        List<DecodedSample> decodedSamples = new ArrayList<>(samples.size());
        Map<ModelKey, Long> modelCounts = new LinkedHashMap<>();
        Map<String, Long> outcomeCounts = new LinkedHashMap<>();
        for (IndexedEvent ev : samples) {
            List<DecodedDecisionRecord> records =
                    decoder.decode(ev.event(), privacyMode, pseudonymizer);
            DecodedDecisionRecord decoded = records.isEmpty() ? null : records.get(0);
            decodedSamples.add(new DecodedSample(ev, decoded));
            if (decoded != null) {
                Actor actor = toActorProto(decoded.actor());
                Decision dec = toDecisionProto(decoded.decision());
                if (!actor.getId().isEmpty() || !actor.getVersion().isEmpty()) {
                    modelCounts.merge(
                            new ModelKey(actor.getId(), actor.getVersion()), 1L, Long::sum);
                }
                String outcome = dec.getSelectedOption();
                if (!outcome.isEmpty()) {
                    outcomeCounts.merge(outcome, 1L, Long::sum);
                }
            }
        }

        // OperationalSummary.
        OperationalSummary.Builder summary =
                OperationalSummary.newBuilder().setTotalEvents(totalEvents);
        for (Map.Entry<String, Long> e : countsByEventTypeKey.entrySet()) {
            summary.addCountsByEventType(
                    OperationalSummary.EventTypeCount.newBuilder()
                            .setEventType(e.getKey())
                            .setCount(e.getValue())
                            .build());
        }
        for (Map.Entry<ModelKey, Long> e : modelCounts.entrySet()) {
            summary.addModelDistribution(
                    OperationalSummary.ModelDistribution.newBuilder()
                            .setModelId(e.getKey().id())
                            .setModelVersion(e.getKey().version())
                            .setEventCount(e.getValue())
                            .build());
        }
        for (Map.Entry<String, Long> e : outcomeCounts.entrySet()) {
            summary.addOutcomeDistribution(
                    OperationalSummary.DecisionOutcomeDistribution.newBuilder()
                            .setOutcome(e.getKey())
                            .setCount(e.getValue())
                            .build());
        }
        OversightCoverage oc = computeOversightCoverage(countsByEventTypeKey, classification);
        summary.setOversightCoverageRate(oc.rate());
        if (oc.decisionsWithoutOversight() > 0) {
            OperationalSummary.RiskIndicator.Builder ri =
                    OperationalSummary.RiskIndicator.newBuilder()
                            .setIndicatorType("decisions_without_oversight")
                            .setCount(oc.decisionsWithoutOversight());
            int added = 0;
            for (DecodedSample ds : decodedSamples) {
                if (added >= MAX_RISK_SAMPLES) break;
                if (ds.decoded() == null) continue;
                if (ds.decoded().oversight().isPresent()) continue;
                ri.addSampleEventHashes(
                        ByteString.copyFrom(ds.event().event().hash().toByteArray()));
                added++;
            }
            summary.addRiskIndicators(ri.build());
        }

        // RepresentativeSample.
        RepresentativeSample.Builder sampleBuilder =
                RepresentativeSample.newBuilder()
                        .setSamplingStrategy(strategy.wireName())
                        .setSampleSize(samples.size());
        for (DecodedSample ds : decodedSamples) {
            sampleBuilder.addSamples(toSampleDecisionProto(ds));
        }

        // TsaCoverage.
        TsaCoverage coverage =
                computeTsaCoverage(coverageInputs, anchors, cadence, reAnchorTriggered);

        return new RichLayer(
                summary.build(),
                sampleBuilder.build(),
                coverage,
                privacyModeWireValue(privacyMode));
    }

    /** Wire-string conversion. Lives here (not on the SDK enum) to keep the SDK enum API stable. */
    public static String privacyModeWireValue(PrivacyMode mode) {
        return switch (mode) {
            case INTERNAL -> "internal";
            case AUDITOR -> "auditor";
            case REGULATOR -> "regulator";
            case PUBLIC -> "public";
        };
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static String schemaHashHex(CarveEvent e) {
        byte[] sh = e.schemaHash();
        return sh == null || sh.length == 0 ? "" : HEX.formatHex(sh);
    }

    private record EventCoverageRecord(long chainSeq, long hlc) {}

    private record ModelKey(String id, String version) {}

    private record DecodedSample(IndexedEvent event, DecodedDecisionRecord decoded) {}

    private record OversightCoverage(double rate, long decisionsWithoutOversight) {}

    private static OversightCoverage computeOversightCoverage(
            Map<String, Long> countsByEventTypeKey, EventClassification cls) {
        long inferenceCount = 0L;
        long oversightCount = 0L;
        for (Map.Entry<String, Long> e : countsByEventTypeKey.entrySet()) {
            if (cls.oversightSchemaHashHex().contains(e.getKey())) {
                oversightCount += e.getValue();
            } else if (cls.inferenceSchemaHashHex().contains(e.getKey())) {
                inferenceCount += e.getValue();
            }
        }
        if (inferenceCount == 0) return new OversightCoverage(0.0, 0L);
        double rate = (double) oversightCount / (double) inferenceCount;
        if (rate > 1.0) rate = 1.0;
        long without = Math.max(0L, inferenceCount - oversightCount);
        return new OversightCoverage(rate, without);
    }

    /**
     * Compute coverage_fraction + max_event_to_first_anchor_gap_millis. Legacy anchors with
     * covers_chain_seq_from == covers_chain_seq_to == 0 are treated as "implicit full coverage"
     * (matches {@code TsaAnchorCoverage}'s convention from TSA_CADENCE Phase 6).
     */
    private static TsaCoverage computeTsaCoverage(
            List<EventCoverageRecord> events,
            List<TsaAnchor> anchors,
            String cadence,
            boolean reAnchorTriggered) {
        TsaCoverage.Builder b =
                TsaCoverage.newBuilder()
                        .setAnchorCount(anchors.size())
                        .setCadence(cadence)
                        .setReAnchorTriggered(reAnchorTriggered);
        if (events.isEmpty() || anchors.isEmpty()) {
            return b.setCoverageFraction(events.isEmpty() ? 1.0 : 0.0).build();
        }
        long covered = 0L;
        long maxGapMillis = 0L;
        for (EventCoverageRecord ev : events) {
            long bestGap = Long.MAX_VALUE;
            boolean evCovered = false;
            for (TsaAnchor a : anchors) {
                boolean implicit = a.getCoversChainSeqFrom() == 0L && a.getCoversChainSeqTo() == 0L;
                boolean inRange =
                        ev.chainSeq() >= a.getCoversChainSeqFrom()
                                && ev.chainSeq() <= a.getCoversChainSeqTo();
                if (implicit || inRange) {
                    evCovered = true;
                    long gap = a.getAnchorTimeHlc() - ev.hlc();
                    if (gap < 0) gap = 0;
                    bestGap = Math.min(bestGap, gap);
                }
            }
            if (evCovered) {
                covered++;
                if (bestGap != Long.MAX_VALUE) maxGapMillis = Math.max(maxGapMillis, bestGap);
            }
        }
        double fraction = (double) covered / (double) events.size();
        return b.setCoverageFraction(fraction)
                .setMaxEventToFirstAnchorGapMillis(maxGapMillis)
                .build();
    }

    // ------------------------------------------------------------------
    // SDK record → proto translation (Q3 boundary mapping)
    // ------------------------------------------------------------------

    private static RepresentativeSample.SampleDecision toSampleDecisionProto(DecodedSample ds) {
        IndexedEvent ev = ds.event();
        RepresentativeSample.SampleDecision.Builder b =
                RepresentativeSample.SampleDecision.newBuilder()
                        .setEventHash(ByteString.copyFrom(ev.event().hash().toByteArray()))
                        .setChainSeq(ev.chainSeq())
                        .setTimestampIso(
                                DateTimeFormatter.ISO_INSTANT.format(
                                        Instant.ofEpochMilli(ev.event().hlc())));
        DecodedDecisionRecord decoded = ds.decoded();
        if (decoded != null) {
            b.setEventType(safeLabel(decoded));
            b.setActor(toActorProto(decoded.actor()));
            b.setSubject(toSubjectProto(decoded.subject()));
            b.setDecision(toDecisionProto(decoded.decision()));
            b.setReferences(toReferencesProto(decoded.references()));
            decoded.oversight()
                    .map(RichReportComputer::toOversightProto)
                    .ifPresent(b::setOversight);
        } else {
            b.setEventType("");
        }
        // spotlight_proof_url — Q5 : empty default until v0.5 spotlight server exists.
        return b.build();
    }

    private static String safeLabel(DecodedDecisionRecord d) {
        return d.decision() == null || d.decision().label() == null ? "" : d.decision().label();
    }

    private static Actor toActorProto(com.carvetrace.sdk.report.decoder.Actor a) {
        if (a == null) return Actor.getDefaultInstance();
        return Actor.newBuilder()
                .setType(nullToEmpty(a.type()))
                .setId(nullToEmpty(a.id()))
                .setVersion(nullToEmpty(a.version()))
                .build();
    }

    private static Subject toSubjectProto(com.carvetrace.sdk.report.decoder.Subject s) {
        if (s == null) return Subject.getDefaultInstance();
        return Subject.newBuilder()
                .setType(nullToEmpty(s.type()))
                .setPseudonymizedId(nullToEmpty(s.pseudonymizedId()))
                .setCorrelationId(nullToEmpty(s.correlationId()))
                .build();
    }

    private static Decision toDecisionProto(com.carvetrace.sdk.report.decoder.Decision d) {
        if (d == null) return Decision.getDefaultInstance();
        Decision.Builder b =
                Decision.newBuilder()
                        .setLabel(nullToEmpty(d.label()))
                        .setSelectedOption(nullToEmpty(d.selectedOption()))
                        .setConfidence(d.confidence())
                        .setRationaleSummary(nullToEmpty(d.rationaleSummary()));
        if (d.reasonCodes() != null) {
            d.reasonCodes().forEach(b::addReasonCodes);
        }
        return b.build();
    }

    private static References toReferencesProto(com.carvetrace.sdk.report.decoder.References r) {
        if (r == null) return References.getDefaultInstance();
        return References.newBuilder()
                .setDatasetHash(nullToEmpty(r.datasetHash()))
                .setModelArtifactHash(nullToEmpty(r.modelArtifactHash()))
                .setPolicyVersion(nullToEmpty(r.policyVersion()))
                .build();
    }

    private static HumanOversight toOversightProto(
            com.carvetrace.sdk.report.decoder.HumanOversight o) {
        if (o == null) return HumanOversight.getDefaultInstance();
        return HumanOversight.newBuilder()
                .setReviewerPseudonym(nullToEmpty(o.reviewerPseudonym()))
                .setAction(nullToEmpty(o.action()))
                .setRationale(nullToEmpty(o.rationale()))
                .setTimestampIso(nullToEmpty(o.timestampIso()))
                .build();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
