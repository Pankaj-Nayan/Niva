package com.niva.backend.identity.application;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.niva.backend.identity.domain.RefreshToken;
import com.niva.backend.identity.domain.RefreshTokenRepository;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.support.IntegrationTest;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

@IntegrationTest
class RefreshTokenCleanupJobTests {

	@Autowired
	private RefreshTokenCleanupJob job;

	@Autowired
	private UserRepository users;

	@Autowired
	private RefreshTokenRepository tokens;

	@Test
	void deletesOnlyExpiredTokensIncludingRevokedOnes() {
		Instant now = Instant.now();
		User user = this.users.save(
				User.register("cleanup-" + UUID.randomUUID() + "@example.com", "{noop}x", "Cleanup", now));
		UUID family = UUID.randomUUID();
		RefreshToken expired = this.tokens.save(token(user, family, now.minus(Duration.ofDays(20))));
		RefreshToken revokedButValid = token(user, family, now.minus(Duration.ofDays(1)));
		revokedButValid.revoke(now);
		this.tokens.save(revokedButValid);
		RefreshToken active = this.tokens.save(token(user, family, now));

		assertThat(this.job.purgeExpired()).isGreaterThanOrEqualTo(1);

		assertThat(this.tokens.existsById(expired.getId())).isFalse();
		assertThat(this.tokens.existsById(revokedButValid.getId())).isTrue();
		assertThat(this.tokens.existsById(active.getId())).isTrue();
	}

	private static RefreshToken token(User user, UUID family, Instant issuedAt) {
		return RefreshToken.issue(user.getId(), family, RefreshTokenService.hash(UUID.randomUUID().toString()),
				issuedAt, Duration.ofDays(14));
	}

}
