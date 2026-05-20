/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.report.rich;

import com.carvetrace.protocol.event.CarveEvent;
import java.util.Iterator;

/**
 * CARVETRACE.V04.RICH_REPORTS Phase 3 — forward-only ordered read over a producer's signed chain.
 *
 * <p>This interface is the {@code carvetrace-verify}-side abstraction that lets {@link
 * RichReportComputer} walk a producer's events without taking a dependency on any specific storage
 * backend (RocksDB, file, JDBC, in-memory). The verify module stays chain-free : the cursor
 * <b>interface</b> lives here ; concrete cursor <b>implementations</b> (e.g. RocksDB-backed) live
 * in the modules that own a storage backend (today {@code carvetrace-cli} via {@code
 * RocksDbCarveDataReader}).
 *
 * <p>Name rationale : not {@code EventIterator} (collides with {@link Iterator} semantics ; would
 * suggest random-access) and not {@code EventSource} (already taken by the live-mode SPI in {@code
 * carvetrace-sdk-java-core} for producing UNSIGNED events). {@code ChainEventCursor} communicates :
 * "ordered positional read over an already-signed chain".
 *
 * <p>Contract :
 *
 * <ul>
 *   <li>{@link #iterator()} returns events in <b>chain-seq ascending</b> order.
 *   <li>The cursor is <b>once-consumable</b> — implementations may close underlying resources after
 *       the iterator is exhausted. Callers that need a second pass open a fresh cursor.
 *   <li>{@code chainSeq} is the 0-based sequence within the producer's chain (same semantics as
 *       {@code RocksDbCarveDataReader.IndexedCarveEvent.chainPosition}).
 * </ul>
 */
public interface ChainEventCursor extends Iterable<ChainEventCursor.IndexedEvent> {

    /**
     * One event paired with its 0-based chain_seq. Matches {@code
     * com.carvetrace.cli.reconcile.carve.RocksDbCarveDataReader.IndexedCarveEvent} — the CLI's
     * RocksDB cursor adapts that record to this one.
     */
    record IndexedEvent(CarveEvent event, long chainSeq) {}
}
