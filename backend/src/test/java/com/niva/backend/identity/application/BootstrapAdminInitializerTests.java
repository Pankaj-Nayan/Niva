package com.niva.backend.identity.application;

import java.time.Duration;
import java.util.Set;

import com.niva.backend.identity.application.IdentityProperties.BootstrapAdmin;
import com.niva.backend.identity.application.IdentityProperties.Invites;
import com.niva.backend.identity.application.IdentityProperties.LoginAttempts;
import com.niva.backend.identity.application.IdentityProperties.Mfa;
import com.niva.backend.identity.application.IdentityProperties.PasswordResets;
import com.niva.backend.identity.application.IdentityProperties.RefreshCookie;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.shared.security.Role;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@IntegrationTest
class BootstrapAdminInitializerTests {

	@Autowired
	private UserAccountService accounts;

	@Autowired
	private UserRepository users;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	@Transactional // rolled back: other tests share this database
	void createsPlatformAdminOnlyWhileNoneExists() {
		this.jdbc.update("update identity_users set role = 'RETIRED' where role = 'PLATFORM_ADMIN'");
		String email = TestFixtures.uniqueEmail();
		BootstrapAdminInitializer initializer = initializer(new BootstrapAdmin(email, "bootstrap-secret-1", "Root"));

		initializer.run(null);
		initializer.run(null);
		String other = TestFixtures.uniqueEmail();
		initializer(new BootstrapAdmin(other, "bootstrap-secret-2", "Root")).run(null);

		User admin = this.users.findByEmail(email).orElseThrow();
		assertThat(admin.getRole()).isEqualTo(Role.PLATFORM_ADMIN);
		assertThat(admin.getHospitalId()).isNull();
		assertThat(admin.getPasswordHash()).doesNotContain("bootstrap-secret-1");
		assertThat(this.users.existsByEmail(other)).isFalse();
	}

	@Test
	void doesNothingWhenNotConfigured() {
		long before = this.users.count();
		initializer(new BootstrapAdmin(null, null, "Root")).run(null);
		assertThat(this.users.count()).isEqualTo(before);
	}

	@Test
	void passwordIsMaskedInToString() {
		assertThat(new BootstrapAdmin("a@b.c", "top-secret", "Root").toString()).doesNotContain("top-secret");
	}

	private BootstrapAdminInitializer initializer(BootstrapAdmin bootstrapAdmin) {
		IdentityProperties properties = new IdentityProperties(Duration.ofMinutes(15), Duration.ofDays(14),
				new RefreshCookie("niva_refresh", true, "/api/v1/auth"), new LoginAttempts(5, 20, Duration.ofMinutes(15)),
				bootstrapAdmin, new Invites(Duration.ofHours(72), 10, Duration.ofMinutes(15)),
				new PasswordResets(Duration.ofHours(1), 3, 10, 10, Duration.ofHours(1)),
				new Mfa(Set.of(), Duration.ofMinutes(10), 30));
		return new BootstrapAdminInitializer(this.accounts, properties);
	}

}
