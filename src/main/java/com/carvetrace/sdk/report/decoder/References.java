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
 * Cryptographic references the {@link Decision} relied on. Hashes are always hex-encoded lowercase.
 *
 * @param datasetHash SHA-256 of the dataset (training / reference / input). Empty when not
 *     applicable to the source proto.
 * @param modelArtifactHash SHA-256 of the model weights or model-version-hash from the source
 *     payload. Empty when not applicable.
 * @param policyVersion policy identifier the decision was made under. Empty when not carried by the
 *     source payload.
 * @param payloadHash SHA-256 of the raw payload bytes (used by {@link RawPayloadFallbackDecoder} to
 *     give the auditor a hash to drill on). Always populated for fallback decodes ; populated as a
 *     best-effort cross-check for first-class decodes.
 */
public record References(
        String datasetHash, String modelArtifactHash, String policyVersion, String payloadHash) {

    public References {
        datasetHash = datasetHash == null ? "" : datasetHash;
        modelArtifactHash = modelArtifactHash == null ? "" : modelArtifactHash;
        policyVersion = policyVersion == null ? "" : policyVersion;
        payloadHash = payloadHash == null ? "" : payloadHash;
    }
}
