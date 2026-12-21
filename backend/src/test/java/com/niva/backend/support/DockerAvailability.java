package com.niva.backend.support;

import org.testcontainers.DockerClientFactory;

public final class DockerAvailability {

	private DockerAvailability() {
	}

	/**
	 * Referenced by {@link IntegrationTest} via {@code @EnabledIf}. On CI ({@code CI=true}, set
	 * by GitHub Actions) integration tests always run, so a missing Docker daemon fails the
	 * build instead of silently skipping tests.
	 */
	public static boolean isAvailable() {
		if ("true".equalsIgnoreCase(System.getenv("CI"))) {
			return true;
		}
		try {
			return DockerClientFactory.instance().isDockerAvailable();
		}
		catch (Throwable ex) {
			return false;
		}
	}

}
