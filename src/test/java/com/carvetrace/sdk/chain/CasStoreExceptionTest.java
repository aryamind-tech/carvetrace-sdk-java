/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

class CasStoreExceptionTest {

    @Test
    void exception_carries_message() {
        CasStoreException e = new CasStoreException("cas failed");
        assertEquals("cas failed", e.getMessage());
    }

    @Test
    void exception_carries_cause() {
        Throwable cause = new RuntimeException("root cause");
        CasStoreException e = new CasStoreException("wrapper", cause);
        assertEquals("wrapper", e.getMessage());
        assertSame(cause, e.getCause());
    }
}
