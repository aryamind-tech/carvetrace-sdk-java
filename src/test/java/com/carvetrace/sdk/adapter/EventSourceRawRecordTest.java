/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.adapter;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.carvetrace.sdk.adapter.EventSource.RawRecord;
import org.junit.jupiter.api.Test;

class EventSourceRawRecordTest {

    @Test
    void raw_record_accessors_round_trip() {
        byte[] payload = "hello".getBytes();
        RawRecord r = new RawRecord(payload, "off-1", "type-A", 1234L);
        assertArrayEquals(payload, r.payload());
        assertEquals("off-1", r.sourceOffset());
        assertEquals("type-A", r.eventType());
        assertEquals(1234L, r.timestampMillis());
    }

    @Test
    void null_payload_rejected() {
        assertThrows(IllegalArgumentException.class, () -> new RawRecord(null, "off", "type", 0L));
    }

    @Test
    void null_source_offset_defaults_to_empty() {
        RawRecord r = new RawRecord("p".getBytes(), null, "t", 0L);
        assertEquals("", r.sourceOffset(), "null offset → empty string");
    }

    @Test
    void null_event_type_defaults_to_empty() {
        RawRecord r = new RawRecord("p".getBytes(), "off", null, 0L);
        assertEquals("", r.eventType(), "null eventType → empty string");
    }
}
