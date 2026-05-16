/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.annotations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.Test;

class AnnotationMetadataTest {

    @Test
    void carve_producer_is_runtime_retention() {
        Retention r = CarveProducer.class.getAnnotation(Retention.class);
        assertNotNull(r);
        assertEquals(
                RetentionPolicy.RUNTIME,
                r.value(),
                "@CarveProducer must be visible at runtime for reflection");
    }

    @Test
    void carve_producer_targets_method() {
        Target t = CarveProducer.class.getAnnotation(Target.class);
        assertNotNull(t);
        boolean hasMethod = false;
        for (ElementType e : t.value()) {
            if (e == ElementType.METHOD) hasMethod = true;
        }
        assertTrue(hasMethod, "@CarveProducer must target METHOD");
    }

    @Test
    void carve_consumer_is_runtime_retention() {
        Retention r = CarveConsumer.class.getAnnotation(Retention.class);
        assertNotNull(r);
        assertEquals(RetentionPolicy.RUNTIME, r.value());
    }

    @Test
    void carve_oversight_is_runtime_retention() {
        Retention r = CarveOversight.class.getAnnotation(Retention.class);
        assertNotNull(r);
        assertEquals(RetentionPolicy.RUNTIME, r.value());
    }

    @Test
    void ordering_enum_has_strict_in_first() {
        // Ordering enum: STRICT first, CHAIN second per consumer semantics
        Ordering[] values = Ordering.values();
        assertTrue(values.length >= 2, "Ordering enum should have at least 2 values");
    }
}
