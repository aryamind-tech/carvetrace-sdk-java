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

import java.util.List;

/**
 * The decision rendered for the {@link Subject} by the {@link Actor}.
 *
 * <p>Under {@link PrivacyMode#PUBLIC}, decoders replace {@link #selectedOption}, {@link
 * #reasonCodes} and {@link #rationaleSummary} with a {@code "[REDACTED: public mode]"} sentinel —
 * the redaction is recorded in {@link PrivacyAnnotation#redactedFields}. {@link #label} (the
 * high-level event-type label, e.g. {@code "ai_inference"}) is always shown so the rendered table
 * is still navigable.
 *
 * @param label high-level decision label, free-text but conventionally the event-type identifier
 *     from {@link com.carvetrace.sdk.aiact.AiActEvents} (e.g. {@code "ai_inference"}, {@code
 *     "human_oversight"}, {@code "biometric_match"}, ...).
 * @param selectedOption the outcome value from the source payload (e.g. {@code "APPROVED"}, {@code
 *     "DENIED"}, {@code "MATCH_FOUND"}, ...). May be redacted in {@link PrivacyMode#PUBLIC}.
 * @param confidence model confidence in {@code [0.0, 1.0]}. {@code Double.NaN} when the source
 *     payload does not carry a confidence value (e.g. {@code HumanOversightEvent}).
 * @param reasonCodes optional explainability codes. May be redacted in {@link PrivacyMode#PUBLIC}.
 * @param rationaleSummary free-text rationale (reviewer rationale, model explainability text,
 *     etc.). May be redacted in {@link PrivacyMode#PUBLIC}.
 */
public record Decision(
        String label,
        String selectedOption,
        double confidence,
        List<String> reasonCodes,
        String rationaleSummary) {

    /** Sentinel used by the raw-payload fallback. */
    public static final Decision RAW_PAYLOAD =
            new Decision("raw_payload", "", Double.NaN, List.of(), "");

    public Decision {
        label = label == null ? "" : label;
        selectedOption = selectedOption == null ? "" : selectedOption;
        reasonCodes = reasonCodes == null ? List.of() : List.copyOf(reasonCodes);
        rationaleSummary = rationaleSummary == null ? "" : rationaleSummary;
    }
}
