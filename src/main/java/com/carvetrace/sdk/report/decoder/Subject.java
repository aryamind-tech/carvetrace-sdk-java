/*
 * Copyright (c) 2026 Aryamind SARL
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 */
package com.carvetrace.sdk.report.decoder;

/**
 * Who or what the decision was about. Subjects are <b>always pseudonymized</b> on the chain ; the
 * {@code pseudonymizedId} carried here is the result of re-pseudonymizing the on-chain pseudonym
 * with the audience-scoped {@link com.carvetrace.sdk.pii.Pseudonymizer} (for {@link
 * PrivacyMode#INTERNAL} it's an identity pass-through ; for other modes it's an HMAC under an
 * audience key).
 *
 * @param type {@code "applicant" | "patient" | "transaction" | "candidate" | ...}. Free-form ;
 *     follows the convention of the source proto. Empty for unknown / fallback.
 * @param pseudonymizedId the audience-scoped subject pseudonym.
 * @param correlationId optional identifier linking related events (session, batch, ...). Empty when
 *     the source proto carries no correlation seam.
 */
public record Subject(String type, String pseudonymizedId, String correlationId) {

    /** Sentinel for fallback decodes that have no subject information. */
    public static final Subject UNKNOWN = new Subject("unknown", "", "");

    public Subject {
        type = type == null ? "" : type;
        pseudonymizedId = pseudonymizedId == null ? "" : pseudonymizedId;
        correlationId = correlationId == null ? "" : correlationId;
    }
}
