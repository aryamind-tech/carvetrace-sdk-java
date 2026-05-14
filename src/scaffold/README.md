# scaffold/ — Step 1 chain primitives (NOT compiled in v0)

The files under `scaffold/io/carvetrace/sdk/chain/` are scaffold copies of the chain
primitives extracted from `onde-store/store-server/.../cas/` and `.../producer/` per
REPACKAGING.FULL **Step 1**.

They are **moved here, not into `src/main/java/`**, because the production extraction
requires :

1. Pulling in 9+ RocksDB column families and their schema migration paths
2. Pulling in the `io.carvetrace.sdk.chain.proto` generated protobuf (currently lives in
   `onde-store` as `io.onde.store.cas.proto`)
3. Per-CF byte-identity verification against the cross-impl harness 28 fixtures
4. Updating ~30 call sites in `onde-store` that currently reach into these classes

This is the recon's "risk #1" — flagged at `/tmp/repackaging-recon.md` lines 60-66 — and
is documented as DEFERRED in the shipped report at `/tmp/repackaging-full-shipped.md`
Step 1 status.

The scaffold copies preserve the package-renamed source so that the focused follow-up
session has the actual code to build on, not a from-memory rewrite. Nothing here
imports cleanly until the `onde-store` dependency is properly excerpted.

**Do NOT add this directory to a Maven `<sourceDirectory>` until Step 1 is fully shipped.**

## What lives here

- `CasStore.java` — the compare-and-swap content-addressable store; the heart of the
  chain primitive.
- `CasStoreException.java` — companion exception type.
- `ProducerContext.java` — the producer-facing chain operations including `doWrite`
  (the canonical chain-extension entry point).

## What's missing

- All 9 RocksDB column families and their `ColumnFamilyHandle`s
- The schema migration logic that handles forward / backward compatible CF upgrades
- The internal proto stubs (`CasEntry`, `SegmentMetadata`, etc.)
- The integration with `ChainHeadStore` — currently each `doWrite` call in `ProducerContext`
  reads/writes head via the store-internal `EmbeddedHeadStore`, which we've replaced with
  the SDK's `ChainHeadStore` interface
- All test infrastructure : `CasStoreTest`, `CasStoreCrashHelper`,
  `CasStoreActiveSetMetadataAuditTest`, `ProducerContextReplicationHashTest`,
  `ProducerContextMultiPartyReplicationTest`

## Cross-impl harness gate

Step 1 has a MANDATORY cross-impl harness 28/28 PASS gate. The bytes produced by
`ProducerContext.doWrite` MUST match the fixtures at
`onde-verify-python/tests/corpus/expected.json` after the migration, otherwise the
extraction has corrupted canonical encoding semantics. This requires a focused
session, not an overnight pass.
