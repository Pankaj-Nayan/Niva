package com.niva.backend.identity.domain;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.shared.security.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class UserTests {

	@ParameterizedTest
	@EnumSource(value = Role.class, names = "PLATFORM_ADMIN", mode = EnumSource.Mode.EXCLUDE)
	void tenantRolesRequireAHospital(Role role) {
		assertThatIllegalArgumentException().isThrownBy(() -> create(role, null));
		assertThat(create(role, UUID.randomUUID()).getHospitalId()).isNotNull();
	}

	@Test
	void platformAdminMustNotBelongToAHospital() {
		assertThatIllegalArgumentException().isThrownBy(() -> create(Role.PLATFORM_ADMIN, UUID.randomUUID()));
		assertThat(create(Role.PLATFORM_ADMIN, null).isActive()).isTrue();
	}

	private static User create(Role role, UUID hospitalId) {
		return User.create("a@example.com", "{noop}x", "A", role, hospitalId, Instant.now());
	}

}
