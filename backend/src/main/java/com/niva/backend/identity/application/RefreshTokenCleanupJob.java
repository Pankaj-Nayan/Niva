package com.niva.backend.identity.application;

import java.time.Clock;

import com.niva.backend.identity.domain.PasswordResetRepository;
import com.niva.backend.identity.domain.RefreshTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes expired refresh tokens and password-reset requests. Revoked-but-unexpired tokens are kept on purpose: they are
 * what makes reuse detection work until the token would have expired anyway.
 */
@Component
class RefreshTokenCleanupJob {

	private static final Logger log = LoggerFactory.getLogger(RefreshTokenCleanupJob.class);

	private final RefreshTokenRepository repository;

	private final PasswordResetRepository passwordResets;

	private final Clock clock;

	RefreshTokenCleanupJob(RefreshTokenRepository repository, PasswordResetRepository passwordResets, Clock clock) {
		this.repository = repository;
		this.passwordResets = passwordResets;
		this.clock = clock;
	}

	@Scheduled(cron = "${niva.identity.refresh-token-cleanup-cron:0 30 3 * * *}", zone = "UTC")
	@Transactional
	public int purgeExpired() {
		this.passwordResets.deleteExpiredBefore(this.clock.instant());
		int deleted = this.repository.deleteExpiredBefore(this.clock.instant());
		if (deleted > 0) {
			log.info("Deleted {} expired refresh token(s)", deleted);
		}
		return deleted;
	}

}
