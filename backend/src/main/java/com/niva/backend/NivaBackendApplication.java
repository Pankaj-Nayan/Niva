package com.niva.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class NivaBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(NivaBackendApplication.class, args);
	}

}
