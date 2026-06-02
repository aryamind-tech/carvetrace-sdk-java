/*
 * Copyright (c) 2026 Aryamind SARL
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.carvetrace.sdk.aiact;

import com.carvetrace.protocol.ai.proto.OversightAction;
import com.carvetrace.protocol.lifecycle.LifecycleSchemaHashes;
import java.util.List;
import java.util.stream.Stream;

/**
 * Single source of truth for the AI Act payload-field side-index catalog (Phase D). Lists which
 * fields are indexed per first-class schema, plus optional enum choices for UI rendering.
 *
 * <p>Both the write-time extractor (ingestion service's {@code AiActPayloadFieldExtractor}) and the
 * read-time UI form ({@code carvetrace-ui-web/src/components/events/PayloadFieldFilter.tsx} via the
 * cli's {@code /api/v1/settings.indexableSchemas}) reference this class. Adding a new indexable
 * field means one edit here ; the extractor and UI pick it up automatically.
 *
 * <h2>PII discipline</h2>
 *
 * Field selection is deliberately PII-free. The cryptographic chain is immutable + queryable
 * through this index — indexing PII in plaintext defeats any downstream redaction. The exclusion
 * list lives below in {@code EXCLUDED_PII_FIELDS} as documentation ; the actual exclusion comes
 * from leaving those fields off the {@link #SCHEMAS} list.
 */
public final class AiActIndexableFields {

    private AiActIndexableFields() {}

    /**
     * Field metadata. {@code choices} is non-empty for enum-typed fields (UI renders a dropdown) ;
     * empty for free-form strings (UI renders a text input).
     */
    public record Field(String name, List<String> choices) {
        public Field {
            if (name == null || name.isEmpty()) {
                throw new IllegalArgumentException("name must be non-empty");
            }
            choices = choices == null ? List.of() : List.copyOf(choices);
        }

        public static Field text(String name) {
            return new Field(name, List.of());
        }

        public static Field choice(String name, List<String> choices) {
            return new Field(name, choices);
        }
    }

    /**
     * Schema descriptor. {@code hashHex} is the 64-char hex of the schema's SHA-256 (matches {@link
     * LifecycleSchemaHashes}) ; {@code label} is for UI display.
     */
    public record Schema(String hashHex, String label, List<Field> fields) {
        public Schema {
            if (hashHex == null || hashHex.length() != 64) {
                throw new IllegalArgumentException("hashHex must be 64-char hex");
            }
            if (label == null || label.isEmpty()) {
                throw new IllegalArgumentException("label must be non-empty");
            }
            fields = fields == null ? List.of() : List.copyOf(fields);
        }
    }

    /** Hex-encoded schema hashes used as canonical IDs in the index keys + the UI catalog. */
    private static String hex(byte[] schemaHash) {
        return java.util.HexFormat.of().formatHex(schemaHash);
    }

    /**
     * The catalog. Edit here to add an indexable field ; the extractor + UI consume this directly.
     */
    public static final List<Schema> SCHEMAS =
            List.of(
                    new Schema(
                            hex(LifecycleSchemaHashes.AI_INFERENCE),
                            "AI Inference",
                            List.of(
                                    Field.text("model_id"),
                                    Field.text("decision"),
                                    // CARVETRACE.LLM.PARITY 2026-06-02 — the input/output blob
                                    // hash couple lets auditors query "show me the inference
                                    // event for THIS output blob". 32-byte hex equality lookup ;
                                    // PII-free by construction (hashes leak nothing about
                                    // content beyond presence).
                                    Field.text("input_blob_hash"),
                                    Field.text("output_blob_hash"),
                                    // F4 — policy hash. Auditors query "decisions made under
                                    // policy version X" via this index.
                                    Field.text("governing_policy_hash"),
                                    // F1 provenance — enum choices for filter UI.
                                    Field.choice("decision_source", decisionSourceChoices()))),
                    new Schema(
                            hex(LifecycleSchemaHashes.HUMAN_OVERSIGHT),
                            "Human Oversight",
                            List.of(Field.choice("action", oversightActionChoices()))));

    private static List<String> decisionSourceChoices() {
        return Stream.of(com.carvetrace.protocol.ai.proto.DecisionSource.values())
                .filter(s -> s != com.carvetrace.protocol.ai.proto.DecisionSource.UNRECOGNIZED)
                .map(Enum::name)
                .toList();
    }

    private static List<String> oversightActionChoices() {
        return Stream.of(OversightAction.values())
                .filter(a -> a != OversightAction.UNRECOGNIZED)
                .filter(a -> a != OversightAction.OVERSIGHT_ACTION_UNSPECIFIED)
                .map(Enum::name)
                .toList();
    }

    /**
     * Documentation-only : fields explicitly NOT indexed because they carry PII or non-equality
     * semantics. Listed here so a future maintainer doesn't accidentally add them. Not consumed by
     * code.
     */
    public static final List<String> EXCLUDED_PII_FIELDS =
            List.of(
                    "AiInferenceEvent.subject_pseudonym",
                    "AiInferenceEvent.input_data_reference",
                    "HumanOversightEvent.reviewer_id",
                    "HumanOversightEvent.override_decision",
                    "HumanOversightEvent.rationale");

    /** Lookup a schema by its hex hash. Returns {@code null} when unknown. */
    public static Schema bySchemaHashHex(String hex) {
        for (Schema s : SCHEMAS) {
            if (s.hashHex().equalsIgnoreCase(hex)) return s;
        }
        return null;
    }

    /** Lookup a schema by its raw 32-byte hash. */
    public static Schema bySchemaHash(byte[] schemaHash) {
        if (schemaHash == null || schemaHash.length != 32) return null;
        return bySchemaHashHex(hex(schemaHash));
    }

    /** {@code true} when the field is configured for indexing on the given schema. */
    public static boolean isIndexed(byte[] schemaHash, String field) {
        Schema s = bySchemaHash(schemaHash);
        if (s == null) return false;
        return s.fields().stream().anyMatch(f -> f.name().equals(field));
    }
}
