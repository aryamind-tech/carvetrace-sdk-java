/*
 * Copyright (c) 2026 Aryamind SARL
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.carvetrace.sdk.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method as a human-oversight handler for an AI inference event. The CarveTrace runtime
 * auto-emits a {@code HumanOversightEvent} payload after the method returns, binding the reviewer's
 * identity + signature + decision to the inference event referenced via {@link
 * #inferenceHashParam()}.
 *
 * <p>Maps to EU AI Act Article 12.2(d) (human oversight measures).
 *
 * <p>Usage :
 *
 * <pre>{@code
 * @CarveOversight(chain = "triage", inferenceHashParam = "inferenceHash")
 * public OversightDecision review(byte[] inferenceHash, String reviewerId, String rationale) {
 *     return collectFromUi(reviewerId, inferenceHash);
 * }
 * }</pre>
 *
 * <p>Status : annotation surface designed; runtime hook deferred to step-22 follow-up (see
 * `/tmp/repackaging-full-shipped.md`).
 *
 * @since 0.2.0 (REPACKAGING.FULL step 22)
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface CarveOversight {

    /**
     * Producer chain to write the oversight event onto (typically the same as the inference chain).
     */
    String chain();

    /** How to obtain the reviewer's signing key. Default : SDK-managed key per reviewerId. */
    String signerStrategy() default "default";

    /** intended_after target — the parameter name holding the inference event hash. */
    String inferenceHashParam() default "inferenceHash";
}
