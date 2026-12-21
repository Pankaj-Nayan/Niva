package com.niva.backend.shared.tenancy;

import java.util.UUID;

import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantContextTests {

	private final HospitalTenantIdentifierResolver resolver = new HospitalTenantIdentifierResolver();

	@Test
	void unboundContextFailsClosed() {
		assertThat(TenantContext.current()).isEmpty();
		assertThat(this.resolver.resolveCurrentTenantIdentifier()).isEqualTo(HospitalTenantIdentifierResolver.NO_TENANT);
		assertThat(this.resolver.isRoot(HospitalTenantIdentifierResolver.NO_TENANT)).isFalse();
		assertThatThrownBy(TenantContext::requireHospitalId).isInstanceOf(MissingTenantException.class);
	}

	@Test
	void hospitalScopeResolvesToTheHospitalAndIsUnboundAfterwards() {
		UUID hospitalId = UUID.randomUUID();
		TenantContext.runAs(TenantScope.hospital(hospitalId), () -> {
			assertThat(TenantContext.requireHospitalId()).isEqualTo(hospitalId);
			assertThat(this.resolver.resolveCurrentTenantIdentifier()).isEqualTo(hospitalId);
			assertThat(this.resolver.isRoot(hospitalId)).isFalse();
		});
		assertThat(TenantContext.current()).isEmpty();
	}

	@Test
	void platformScopeIsRootAndHasNoHospital() {
		TenantContext.runAs(TenantScope.platformWide(), () -> {
			assertThat(TenantContext.isPlatformScope()).isTrue();
			assertThat(TenantContext.currentHospitalId()).isEmpty();
			assertThat(this.resolver.isRoot(this.resolver.resolveCurrentTenantIdentifier())).isTrue();
		});
	}

	@Test
	void scopeMustBeEitherHospitalOrPlatform() {
		assertThatIllegalArgumentException().isThrownBy(() -> new TenantScope(UUID.randomUUID(), true));
		assertThatIllegalArgumentException().isThrownBy(() -> new TenantScope(null, false));
	}

}
