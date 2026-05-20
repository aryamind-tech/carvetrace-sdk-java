/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.aiact;

import com.carvetrace.protocol.ai.proto.BiasMonitoringEvent;
import com.carvetrace.protocol.ai.proto.BiometricMatchEvent;
import com.carvetrace.protocol.ai.proto.DatasetReferenceEvent;
import com.carvetrace.protocol.event.CarveEvent;
import com.carvetrace.protocol.event.EventHash;
import com.carvetrace.protocol.evidence_ai.proto.ModelRegistrationEvent;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import com.carvetrace.protocol.producer.WriteResult;
import com.carvetrace.sdk.chain.ProducerContext;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * CARVETRACE.AI_ACT.PRIMITIVES — convenience helpers for writing the AI Act lifecycle event types
 * to a {@link ProducerContext} without making the caller manually pick the right {@code schemaHash}
 * from {@link LifecycleSchemaHashes} or encode the proto to bytes.
 *
 * <p>Static methods only — no state, no instance. Each method :
 *
 * <ol>
 *   <li>Serialises the proto event to bytes via {@code toByteArray()}.
 *   <li>Looks up the matching schema hash from {@link LifecycleSchemaHashes}.
 *   <li>Writes via {@link ProducerContext#writeEvent(byte[], String, byte[], List)} with a
 *       descriptive {@code eventType} for the F1 index.
 * </ol>
 *
 * <p>The {@code eventType} strings line up with the heuristic event-type classifier in the report
 * side so periodic reports render each event with a meaningful label rather than "—".
 *
 * <h2>Fairness-metrics policy</h2>
 *
 * The {@link #writeBiasMonitoring} method accepts a {@link BiasMonitoringEvent} containing fairness
 * metrics computed by the customer. CarveTrace ATTESTS the values verbatim ; CarveTrace does NOT
 * compute fairness metrics. This split is essential for liability isolation : the customer's
 * statistical methodology stays with the customer, while CarveTrace's role is cryptographic seal of
 * what the customer reported.
 */
public final class AiActEvents {

    /** Event-type label for ModelRegistrationEvent. Matches the report-side classifier. */
    public static final String EVENT_TYPE_MODEL_REGISTRATION = "ai.model.registration";

    /** Event-type label for DatasetReferenceEvent. */
    public static final String EVENT_TYPE_DATASET_REFERENCE = "ai.dataset.reference";

    /** Event-type label for BiasMonitoringEvent. */
    public static final String EVENT_TYPE_BIAS_MONITORING = "ai.bias.monitoring";

    /** Event-type label for BiometricMatchEvent (CARVETRACE.ARTICLE_12_2C_12_4.BIOMETRIC_MATCH). */
    public static final String EVENT_TYPE_BIOMETRIC_MATCH = "ai.biometric.match";

    private AiActEvents() {}

    /**
     * Write a {@link ModelRegistrationEvent} to the chain. Use at model boot / rollout.
     *
     * @return the produced {@link CarveEvent}'s {@link EventHash} for downstream referencing (e.g.
     *     by subsequent {@link BiasMonitoringEvent} via {@code model_version_hash}).
     */
    public static WriteResult writeModelRegistration(
            ProducerContext ctx, ModelRegistrationEvent event) throws IOException {
        Objects.requireNonNull(ctx, "ctx");
        Objects.requireNonNull(event, "event");
        return ctx.writeEvent(
                event.toByteArray(),
                EVENT_TYPE_MODEL_REGISTRATION,
                LifecycleSchemaHashes.MODEL_REGISTRATION,
                List.of());
    }

    /**
     * Write a {@link DatasetReferenceEvent} to the chain. Use at dataset acquisition or when a
     * dataset is repurposed for a new role (training → validation, etc.).
     */
    public static WriteResult writeDatasetReference(
            ProducerContext ctx, DatasetReferenceEvent event) throws IOException {
        Objects.requireNonNull(ctx, "ctx");
        Objects.requireNonNull(event, "event");
        return ctx.writeEvent(
                event.toByteArray(),
                EVENT_TYPE_DATASET_REFERENCE,
                LifecycleSchemaHashes.DATASET_REFERENCE,
                List.of());
    }

    /**
     * Write a {@link BiasMonitoringEvent} to the chain. CarveTrace attests the customer- computed
     * fairness metrics verbatim ; CarveTrace does NOT compute them.
     *
     * <p>{@code intendedAfter} causal links to the matching {@link ModelRegistrationEvent} are the
     * caller's responsibility — typically empty list, but operators with the registration event's
     * chain hash MAY pass it for explicit lineage.
     */
    public static WriteResult writeBiasMonitoring(
            ProducerContext ctx, BiasMonitoringEvent event, List<EventHash> intendedAfter)
            throws IOException {
        Objects.requireNonNull(ctx, "ctx");
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(intendedAfter, "intendedAfter");
        return ctx.writeEvent(
                event.toByteArray(),
                EVENT_TYPE_BIAS_MONITORING,
                LifecycleSchemaHashes.BIAS_MONITORING,
                intendedAfter);
    }

    /**
     * Write a {@link BiometricMatchEvent} to the chain. Use at each biometric match operation
     * against a reference database.
     *
     * <p>Privacy-by-design : the proto carries only template <em>hashes</em>, never raw biometric
     * data. See {@link com.carvetrace.protocol.ai.proto.BiometricMatchEvent#getInputTemplateHash()}
     * and the verify-side {@code BiometricMatchAudit} for enforcement.
     *
     * <p>{@code intendedAfter} causal links to the matching {@link
     * com.carvetrace.protocol.evidence_ai.proto.ModelRegistrationEvent} are the caller's
     * responsibility — typically empty list, but operators with the registration event's chain hash
     * MAY pass it for explicit lineage.
     */
    public static WriteResult writeBiometricMatch(
            ProducerContext ctx, BiometricMatchEvent event, List<EventHash> intendedAfter)
            throws IOException {
        Objects.requireNonNull(ctx, "ctx");
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(intendedAfter, "intendedAfter");
        return ctx.writeEvent(
                event.toByteArray(),
                EVENT_TYPE_BIOMETRIC_MATCH,
                LifecycleSchemaHashes.BIOMETRIC_MATCH,
                intendedAfter);
    }
}
