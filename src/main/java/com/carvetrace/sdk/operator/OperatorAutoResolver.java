/*
 * Copyright (c) 2026 Aryamind SARL
 * Licensed under the Apache License, Version 2.0
 */
package com.carvetrace.sdk.operator;

import com.carvetrace.protocol.ai.proto.OperatorIdentity;
import java.util.Optional;

/**
 * CARVETRACE.ARTICLE_12_2A.OPERATOR_IDENTIFICATION — strategy for auto-binding the current Article
 * 12.2(a) operator from the runtime authentication context (typically Spring Security, but the
 * interface is framework-agnostic).
 *
 * <p>Implementations live in framework-specific modules :
 *
 * <ul>
 *   <li>{@code carvetrace-sdk-spring-boot-starter} — {@code SpringSecurityOperatorAutoResolver}
 *   <li>headless services — supply a custom resolver that reads from a service-account token
 * </ul>
 *
 * <p>When no authentication context is present, the resolver returns {@link Optional#empty()} ; the
 * caller is responsible for the fallback policy (e.g. emit with no operator + log a warning, or
 * default to {@code OPERATOR_TYPE_AUTOMATED_SYSTEM} for cron-driven workloads).
 */
@FunctionalInterface
public interface OperatorAutoResolver {

    /** Returns the operator identity for the current execution context, if resolvable. */
    Optional<OperatorIdentity> resolveCurrent();

    /** A resolver that always returns empty (useful as a safe default in tests). */
    static OperatorAutoResolver none() {
        return Optional::empty;
    }
}
