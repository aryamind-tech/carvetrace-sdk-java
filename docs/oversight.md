# Human Oversight Tracking — `@CarveOversight` (Step 22)

The `@CarveOversight` annotation marks a method as a **human-oversight handler**. The
CarveTrace runtime auto-emits `HumanOversightEvent` payloads when the method is invoked,
binding the reviewer's identity + signature + decision to the inference event being
reviewed.

## Annotation contract

```java
public @interface CarveOversight {
    /** Producer chain to write the oversight event onto (typically the same as the inference chain). */
    String chain();
    /** How to obtain the reviewer's signing key. Default : SDK-managed key per reviewerId. */
    String signerStrategy() default "default";
    /** intended_after target — the parameter name holding the inference event hash. */
    String inferenceHashParam() default "inferenceHash";
}
```

## Usage

```java
@Service
public class TriageReviewer {

    @CarveOversight(chain = "triage", inferenceHashParam = "inferenceHash")
    public OversightDecision review(byte[] inferenceHash, String reviewerId, String rationale) {
        // Reviewer interaction (UI flow, queue consumer, etc.)
        OversightDecision decision = collectFromUi(reviewerId, inferenceHash);
        // Returning the decision triggers the runtime to :
        //  1. Build a HumanOversightEvent payload from (decision, reviewerId, rationale, hlcNow)
        //  2. Sign it with the reviewer's key (per signerStrategy)
        //  3. Write it to the chain with intended_after = [inferenceHash]
        return decision;
    }
}
```

## Cross-producer causal links

`HumanOversightEvent` chains follow the **Position 1** (best-effort) `intended_after` policy :
the oversight event references the inference event hash even when the two events live on
different producer chains. Verifiers traversing the oversight chain alone can independently
fetch the inference event by hash to re-validate the cross-producer link.

## Why this matters for Article 12.2(d)

Article 12.2(d) requires "human oversight measures" to be logged. The cryptographic
binding between the oversight event and the inference event :
- proves the reviewer **saw** that specific inference (chain hash equality)
- proves the reviewer **decided** at a specific HLC (envelope HLC)
- proves the decision was **signed by the reviewer's key** (not the system's)
- prevents post-hoc tampering with the oversight record (chain integrity)

This combination meets the evidence-grade bar that makes Article 12 logs admissible in
regulator audits.

## Status

Annotation surface designed. Runtime hook deferred to step-22 follow-up
(see `/tmp/repackaging-full-shipped.md` Step 22 status).
