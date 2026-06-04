/*
 * Copyright (c) 2026 Aryamind SARL. All rights reserved.
 *
 * This file is part of CarveTrace commercial software.
 * Use is governed by the proprietary license at the repository root
 * (see LICENSE file). Commercial license terms apply.
 */
package com.carvetrace.sdk.session;

import com.carvetrace.protocol.ai.proto.AiSessionEnded;
import com.carvetrace.protocol.ai.proto.AiSessionEvent;
import com.carvetrace.protocol.ai.proto.AiSessionStarted;
import com.carvetrace.protocol.ai.proto.EndReason;
import com.carvetrace.protocol.event.EventHash;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.sdk.pro.causal.CausalContext;
import com.carvetrace.sdk.pro.producer.EventProducer;
import com.google.protobuf.ByteString;
import java.io.Closeable;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/**
 * Session API for grouping a related batch of AI inferences (or other domain events) under a common
 * envelope. Maps to {@code AiSessionEvent} (started + ended pair) in {@code ai_event.proto} and to
 * EU AI Act Article 12.2(a) batch / multi-step record-keeping.
 *
 * <p>Pattern :
 *
 * <pre>{@code
 * try (CarveSession session = CarveSession.start(producer, "batch-2026-05-14",
 *         Map.of("model_id", "resume-screen-v3.0"))) {
 *     for (Resume r : batch) {
 *         AiInferenceEvent inf = score(r);
 *         producer.write().payload(inf.toByteArray()).send();
 *         // intended_after auto-populated with session.startHash() inside the try block
 *     }
 * } // .close() emits AiSessionEnded with intended_after = [startHash]
 * }</pre>
 *
 * @since 0.2.0 (REPACKAGING.FULL step 24)
 */
public final class CarveSession implements Closeable {

    private static final Duration DEFAULT_TIMEOUT = Duration.ofHours(24);

    /**
     * Schema identifier for AiSessionStarted (32-byte SHA-256, lazy-loaded from the schema
     * registry).
     */
    private static final String SCHEMA_TAG_STARTED = "ai.session.started";

    private static final String SCHEMA_TAG_ENDED = "ai.session.ended";

    private final EventProducer producer;
    private final String sessionId;
    private final Map<String, String> metadata;
    private final Duration timeout;
    private final long startedHlc;
    private final EventHash startHash;
    private boolean closed;

    private CarveSession(
            EventProducer producer,
            String sessionId,
            Map<String, String> metadata,
            Duration timeout,
            long startedHlc,
            EventHash startHash) {
        this.producer = producer;
        this.sessionId = sessionId;
        this.metadata = metadata;
        this.timeout = timeout;
        this.startedHlc = startedHlc;
        this.startHash = startHash;
    }

    /** Start a session bound to a producer, emitting the AiSessionStarted event. */
    public static CarveSession start(
            EventProducer producer, String sessionId, Map<String, String> metadata)
            throws IOException {
        return start(producer, sessionId, metadata, DEFAULT_TIMEOUT);
    }

    public static CarveSession start(
            EventProducer producer,
            String sessionId,
            Map<String, String> metadata,
            Duration timeout)
            throws IOException {
        Objects.requireNonNull(producer, "producer");
        Objects.requireNonNull(sessionId, "sessionId");
        Map<String, String> meta = Map.copyOf(Objects.requireNonNull(metadata, "metadata"));
        Duration t = Objects.requireNonNull(timeout, "timeout");
        long now = System.currentTimeMillis();
        // Build the session-started payload as the canonical AiSessionEvent proto envelope
        // wrapping an AiSessionStarted (matches the cli session-start command's wire shape so
        // SDK and CLI emissions are byte-shape-compatible). Pin schema_hash to AI_SESSION_EVENT
        // so the dashboard / report classifiers recognize the event without proto auto-detect.
        AiSessionStarted.Builder started =
                AiSessionStarted.newBuilder()
                        .setSessionId(sessionId)
                        .setStartedHlc(now)
                        .setExpectedEndHlc(now + t.toMillis())
                        .putAllMetadata(meta);
        AiSessionEvent envelope = AiSessionEvent.newBuilder().setStarted(started).build();
        // CARVETRACE.FORGEABILITY Phase N3 (2026-06-04) — typed payload(Message) path : runs the
        // PII registry check against AiSessionEvent's descriptor + derives the canonical
        // schema_hash. The .schemaHash(AI_SESSION_EVENT) call is preserved for clarity ; the
        // SCHEMA_INTEGRITY Phase 1 derive-and-assert at send() proves they agree byte-for-byte.
        EventHash startedHash =
                producer.write()
                        .payload(envelope)
                        .eventType(SCHEMA_TAG_STARTED)
                        .schemaHash(LifecycleSchemaHashes.AI_SESSION_EVENT)
                        .send()
                        .hash();
        return new CarveSession(producer, sessionId, meta, t, now, startedHash);
    }

    public String sessionId() {
        return sessionId;
    }

    public Map<String, String> metadata() {
        return metadata;
    }

    public Duration timeout() {
        return timeout;
    }

    public long startedHlc() {
        return startedHlc;
    }

    public EventHash startHash() {
        return startHash;
    }

    /**
     * Run {@code action} with the session's start hash auto-applied as {@code intended_after} on
     * every producer write inside the action. Pattern matches {@link
     * CausalContext#runWithCausalContext}.
     */
    public void runInSession(Runnable action) {
        Objects.requireNonNull(action, "action");
        CausalContext.runWithCausalContext(startHash, action);
    }

    @Override
    public void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        long now = System.currentTimeMillis();
        AiSessionEnded ended =
                AiSessionEnded.newBuilder()
                        .setSessionId(sessionId)
                        .setSessionStartHash(ByteString.copyFrom(startHash.toByteArray()))
                        .setEndedHlc(now)
                        .setReason(EndReason.NORMAL)
                        .build();
        AiSessionEvent envelope = AiSessionEvent.newBuilder().setEnded(ended).build();
        // Phase N3 — typed payload(Message) ; see start() for rationale.
        producer.write()
                .payload(envelope)
                .eventType(SCHEMA_TAG_ENDED)
                .schemaHash(LifecycleSchemaHashes.AI_SESSION_EVENT)
                .intendedAfter(startHash)
                .send();
    }
}
