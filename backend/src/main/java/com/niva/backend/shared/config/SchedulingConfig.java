package com.niva.backend.shared.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables {@code @Scheduled} jobs. Jobs must be idempotent: with several instances running,
 * each instance executes them. Disable with {@code niva.scheduling.enabled=false}.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty(name = "niva.scheduling.enabled", matchIfMissing = true)
class SchedulingConfig {

}
