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
 * Per-record cryptographic anchoring. Lets the auditor drill from a decoded record back to the
 * exact CarveEvent on the chain and verify the producer's signature against the producer
 * fingerprint.
 *
 * @param payloadHash SHA-256 of the raw payload bytes (hex, lowercase).
 * @param previousRecordHash chain-link to the predecessor event (hex of {@code CarveEvent
 *     parentHash} bytes). Empty for the genesis event.
 * @param signature producer ECDSA signature over the CarveEvent preimage (hex of {@code CarveEvent
 *     producerSignature} bytes).
 */
public record Integrity(String payloadHash, String previousRecordHash, String signature) {

    public Integrity {
        payloadHash = payloadHash == null ? "" : payloadHash;
        previousRecordHash = previousRecordHash == null ? "" : previousRecordHash;
        signature = signature == null ? "" : signature;
    }
}
