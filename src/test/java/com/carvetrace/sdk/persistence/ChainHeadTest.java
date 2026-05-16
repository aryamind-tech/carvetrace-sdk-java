/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.persistence;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.carvetrace.protocol.event.EventHash;
import org.junit.jupiter.api.Test;

class ChainHeadTest {

    @Test
    void genesis_sentinel_has_genesis_hash_and_zero_seq_hlc() {
        assertEquals(EventHash.GENESIS, ChainHead.GENESIS.hash());
        assertEquals(0L, ChainHead.GENESIS.producerSeq());
        assertEquals(0L, ChainHead.GENESIS.hlc());
    }

    @Test
    void record_accessors_round_trip() {
        byte[] h = new byte[32];
        h[0] = 5;
        ChainHead ch = new ChainHead(new EventHash(h), 42L, 1234567L);
        assertEquals(42L, ch.producerSeq());
        assertEquals(1234567L, ch.hlc());
        assertArrayEquals(h, ch.hash().toByteArray());
    }

    @Test
    void equals_compares_all_fields() {
        byte[] h1 = new byte[32];
        h1[0] = 1;
        byte[] h2 = new byte[32];
        h2[0] = 2;
        ChainHead a = new ChainHead(new EventHash(h1), 1, 100);
        ChainHead b = new ChainHead(new EventHash(h1), 1, 100);
        ChainHead c = new ChainHead(new EventHash(h2), 1, 100);
        ChainHead d = new ChainHead(new EventHash(h1), 2, 100);
        assertEquals(a, b);
        assertNotEquals(a, c);
        assertNotEquals(a, d);
    }
}
