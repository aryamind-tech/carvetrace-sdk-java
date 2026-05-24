# CarveTrace SDK for Java

Proprietary commercial producer-side SDK for the CarveTrace verifiable event
system. Single jar — ships the full producer surface plus the production
runtime.

## What's in the jar

Producer surface (declarative):
- `@CarveProducer`, `@CarveConsumer`, `@CarveAggregationProducer`,
  `@CarveOversight`, `@MultiPartySigner`, `@Ordering` annotations
- `@PII` annotation + `Pseudonymizer` / `PseudonymKeyStore` interfaces

Production runtime:
- `EventProducer` (fluent, batching, backpressure)
- `CarveSession`, `CarveRetention`, `CarveBridge` (Kafka), `CarveMigrator`,
  `CarvePackager` (bundle export)
- `EventSigner` (ECDSA-P256) + `Pkcs11EventSigner` (HSM)
- `CarveRuntime` + `CarveAnnotationRegistrar` (annotation runtime)
- `CausalContext` (ScopedValue-backed propagation across virtual threads)
- `ReorderBuffer` (consumer-side causal ordering)
- `AggregationProducerProcessor` (RocksDB-backed partial-state store)
- `TsaAnchorChainEmitter` + `AnchorPublisher` family
  (`File`/`S3`/`Syslog`/`HttpWebhook`/`Composite`)
- AI Act decoders + Article 12 / Annex IV report builders

## License

Aryamind Proprietary Commercial License. See `LICENSE.txt` at the repository
root. Not for redistribution. Bundled with commercial CarveTrace licenses.

## History

Pre-2026-05-24 this repo was `carvetrace-sdk-java-core` (Apache 2.0). On
2026-05-24 the proprietary `carvetrace-sdk-java-pro` was folded in and the
combined jar relicensed as proprietary commercial. The cross-impl harness
(22/22 fixtures, byte-for-byte agreement Java ↔ Python verifier) was
preserved across the merge — preimage encoding is unchanged and lives in
the sibling Apache 2.0 `carvetrace-protocol` module.

## Usage

See `carvetrace-samples/` for working sample apps that exercise this module
through `carvetrace-sdk-spring-boot-starter`.
