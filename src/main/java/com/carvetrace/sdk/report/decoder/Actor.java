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
 * Who or what made the decision. Aligns with the consensus AI-evidence-record format used by
 * TrueScreen / CertifiedData / FireTail.
 *
 * @param type one of {@code "ai_system" | "human" | "human_team" | "external_human" | "hybrid" |
 *     "unknown"}. {@code "unknown"} is reserved for the {@link RawPayloadFallbackDecoder} output.
 * @param id pseudonymized identifier of the actor (model_id for AI ; operator pseudonym for
 *     humans). May be empty for fallback decodes.
 * @param version model version, workflow version, or empty when not applicable.
 */
public record Actor(String type, String id, String version) {

    /** Sentinel for unknown actors (used by the raw-payload fallback). */
    public static final Actor UNKNOWN = new Actor("unknown", "", "");

    /** Constructor normalises nulls to empty strings to keep downstream rendering simple. */
    public Actor {
        type = type == null ? "" : type;
        id = id == null ? "" : id;
        version = version == null ? "" : version;
    }
}
