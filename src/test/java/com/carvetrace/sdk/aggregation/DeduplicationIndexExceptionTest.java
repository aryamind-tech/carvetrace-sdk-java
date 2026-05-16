/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.aggregation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

class DeduplicationIndexExceptionTest {

    @Test
    void exception_carries_message() {
        DeduplicationIndexException e = new DeduplicationIndexException("dedup failed");
        assertEquals("dedup failed", e.getMessage());
    }

    @Test
    void exception_carries_cause() {
        Throwable cause = new RuntimeException("root");
        DeduplicationIndexException e = new DeduplicationIndexException("wrapper", cause);
        assertSame(cause, e.getCause());
    }
}
