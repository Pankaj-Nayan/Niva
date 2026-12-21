package com.niva.backend.identity.application;

import java.time.Duration;

import com.niva.backend.identity.application.IdentityProperties.BootstrapAdmin;
import com.niva.backend.identity.application.IdentityProperties.LoginAttempts;
import com.niva.backend.identity.application.IdentityProperties.RefreshCookie;
import com.niva.backend.identity.domain.User;
import com.niva.backend.identity.domain.UserRepository;
import com.niva.backend.shared.security.Role;
import com.niva.backend.support.IntegrationTest;
import com.niva.backend.support.TestFixtures;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

@IntegrationTest
class BootstrapAdminInitializerTests {

	@Autowired
	private UserAccountService accounts;

	@Autowired
	private UserRepository users;

	@Test
	void createsPlatformAdminOnceAndIsIdempotent() {
		String email = TestFixtures.uniqueEmail();
		BootstrapAdminInitializer initializer = initializer(new BootstrapAdmin(email, "bootstrap-secret-1", "Root"));

		initializer.run(null);
		initializer.run(null);

		User admin = this.users.findByEmail(email).orElseThrow();
		assertThat(admin.getRole()).isEqualTo(Role.PLATFORM_ADMIN);
		assertThat(admin.getHospitalId()).isNull();
		assertThat(admin.getPasswordHash()).doesNotContain("bootstrap-secret-1");
		assertThat(this.users.findAll().stream().filter(u -> u.getEmail().equals(email))).hasSize(1);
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
				bootstrapAdmin);
		return new BootstrapAdminInitializer(this.accounts, properties);
	}

}
