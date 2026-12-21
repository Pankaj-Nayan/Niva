package com.niva.backend.support;

import org.testcontainers.DockerClientFactory;

public final class DockerAvailability {

	private DockerAvailability() {
	}

	/** Referenced by {@link IntegrationTest} via {@code @EnabledIf}. */
	public static boolean isAvailable() {
		try {
			return DockerClientFactory.instance().isDockerAvailable();
		}
		catch (Throwable ex) {
			return false;
		}
	}

}
