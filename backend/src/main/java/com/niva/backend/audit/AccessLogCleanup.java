package com.niva.backend.audit;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class AccessLogCleanup {

	private static final Logger log = LoggerFactory.getLogger(AccessLogCleanup.class);

	private final AccessEntryRepository entries;

	private final TransactionTemplate transactions;

	private final AuditProperties properties;

	private final Clock clock;

	AccessLogCleanup(AccessEntryRepository entries, TransactionTemplate transactions, AuditProperties properties,
			Clock clock) {
		this.entries = entries;
		this.transactions = transactions;
		this.properties = properties;
		this.clock = clock;
	}

	@Scheduled(cron = "${niva.audit.cleanup-cron:0 0 4 * * *}", zone = "UTC")
	int deleteExpired() {
		Instant before = this.clock.instant().minus(this.properties.retention());
		int total = 0;
		int deleted;
		do {
			deleted = this.transactions.execute(status -> this.entries.deleteSomeBefore(before));
			total += deleted;
		}
		while (deleted > 0);
		if (total > 0) {
			log.info("Deleted {} expired access log entries", total);
		}
		return total;
	}

}
