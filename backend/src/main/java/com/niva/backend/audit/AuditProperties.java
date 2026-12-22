package com.niva.backend.audit;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param retention how long entries are kept */
@ConfigurationProperties("niva.audit")
record AuditProperties(@DefaultValue("365d") Duration retention) {
}
