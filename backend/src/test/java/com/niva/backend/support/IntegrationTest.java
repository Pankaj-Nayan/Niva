package com.niva.backend.support;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.condition.EnabledIf;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Full application context against real MySQL and Redis containers. Skipped (not failed) when
 * Docker is not running locally; CI must run with Docker so these always execute there.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, TestFixtures.class, RecordingNotificationSender.class,
		RecordingSmsSender.class, RecordingWhatsAppSender.class,
		FastPasswordEncoder.class,
		StubAiService.Config.class, StubVoiceAgent.Config.class })
@EnabledIf(value = "com.niva.backend.support.DockerAvailability#isAvailable",
		disabledReason = "Docker is not available")
public @interface IntegrationTest {

}
