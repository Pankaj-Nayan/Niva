package com.niva.backend.demo;

import com.niva.backend.receptionist.DemoPatients;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** Without this bean nobody can sign in as a demo patient, so it must not exist outside a demo. */
class DemoPatientListTests {

	private final ApplicationContextRunner application = new ApplicationContextRunner()
		.withUserConfiguration(DemoPatientList.class);

	@Test
	void existsInADemo() {
		this.application.withPropertyValues("spring.profiles.active=dev,demo")
			.run(context -> assertThat(context).hasSingleBean(DemoPatients.class));
	}

	@ParameterizedTest
	@ValueSource(strings = { "dev", "test", "prod", "prod,demo", "demo,prod" })
	void existsNowhereElse(String profiles) {
		this.application.withPropertyValues("spring.profiles.active=" + profiles)
			.run(context -> assertThat(context).doesNotHaveBean(DemoPatients.class));
	}

	@Test
	void hasPatientsOfTheDemoHospitalOnly() {
		assertThat(new DemoPatientList().of("demo")).hasSize(4);
		assertThat(new DemoPatientList().of("city-general")).isEmpty();
	}

}
