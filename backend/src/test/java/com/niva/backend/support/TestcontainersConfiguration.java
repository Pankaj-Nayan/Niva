package com.niva.backend.support;

import java.util.Map;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	@Bean
	@ServiceConnection
	MySQLContainer mysqlContainer() {
		// Throwaway data: keep it in memory and skip fsync. Same engine, much faster commits.
		return new MySQLContainer(DockerImageName.parse("mysql:8.4")).withTmpFs(Map.of("/var/lib/mysql", "rw"))
			.withCommand("--innodb-flush-log-at-trx-commit=0", "--skip-log-bin");
	}

	@Bean
	@ServiceConnection(name = "redis")
	GenericContainer<?> redisContainer() {
		return new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine")).withExposedPorts(6379);
	}

}
