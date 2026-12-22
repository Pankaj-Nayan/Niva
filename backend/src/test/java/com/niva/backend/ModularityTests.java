package com.niva.backend;

import org.junit.jupiter.api.Test;

import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fails the build if a module reaches into another module's internals, depends on a module not
 * listed in its {@code allowedDependencies}, or modules form a cycle.
 */
class ModularityTests {

	private final ApplicationModules modules = ApplicationModules.of(NivaBackendApplication.class);

	@Test
	void verifyModuleBoundaries() {
		this.modules.verify();
	}

	@Test
	void allPlannedModulesAreDetected() {
		assertThat(this.modules.stream().map(ApplicationModule::getIdentifier).map(Object::toString))
			.containsExactlyInAnyOrder("shared", "identity", "hospital", "department", "doctor", "patient",
					"appointment", "receptionist", "notification", "demo");
	}

}
