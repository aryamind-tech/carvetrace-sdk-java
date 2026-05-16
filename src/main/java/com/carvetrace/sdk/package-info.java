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
/**
 * Carvetrace SDK for Java — Apache 2.0 core. Hosts the public developer contract: declarative
 * annotations (T33) and the read-side {@link com.carvetrace.sdk.compound.CompoundEvent
 * CompoundEvent} decode for T22 atomic multi-output events.
 *
 * <p>Primitives for creating, signing, serialising, and verifying events live in the sibling Apache
 * 2.0 modules {@code com.carvetrace:carvetrace-protocol} (transitive dependency of this artifact)
 * and {@code com.carvetrace:carvetrace-verify}. Production-grade producer / consumer / aggregation
 * runtime ships in the proprietary {@code com.carvetrace:carvetrace-sdk-java-pro} module.
 */
package com.carvetrace.sdk;
