package com.niva.backend.shared.security;

import java.util.List;

import jakarta.servlet.DispatcherType;
import com.niva.backend.shared.tenancy.TenantContextFilter;
import com.niva.backend.shared.web.CorrelationIdFilter;
import com.niva.backend.shared.web.ProblemResponses;
import com.nimbusds.jose.jwk.RSAKey;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Stateless bearer-token security for the whole API.
 * <ul>
 * <li>URL rules below cover only coarse access (public vs authenticated). Role checks belong on
 * application services or controllers with {@code @PreAuthorize}.</li>
 * <li>Revocation: {@link RevocationFilter} checks on every request that the account and its hospital
 * are still active.</li>
 * <li>Tenant isolation: {@link TenantContextFilter} binds the caller's hospital for the request.
 * Hibernate then filters all tenant-owned data by it.</li>
 * <li>AI services call {@code /api/v1/ai-tools/**}, which has its own filter chain.
 * {@code /internal/**} stays closed.</li>
 * <li>Patients on a hospital's website call {@code /api/v1/patient-chat/**} and
 * {@code /api/v1/my-care/**}, likewise separate.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
class SecurityConfig {

	private static final String[] PUBLIC_AUTH_ENDPOINTS = { "/api/v1/auth/login", "/api/v1/auth/refresh",
			"/api/v1/auth/logout", "/api/v1/auth/mfa/verify", "/api/v1/auth/mfa/setup",
			"/api/v1/auth/mfa/setup/confirm", "/api/v1/auth/password-reset", "/api/v1/auth/password-reset/confirm",
			"/api/v1/invites/accept" };

	/**
	 * The AI tool API accepts service tokens only. Its decoder requires another audience than the
	 * main one, so user tokens don't work here and service tokens don't work anywhere else.
	 */
	@Bean
	@Order(1)
	SecurityFilterChain aiToolsSecurityFilterChain(HttpSecurity http, RSAKey jwtSigningKey,
			JwtProperties jwtProperties, ProblemResponses problems) throws Exception {
		return serviceTokenChain(ServiceTokens.AUDIENCE_TOOLS, ServiceTokens.SCOPE_TOOLS, http, jwtSigningKey,
				jwtProperties, problems, "/api/v1/ai-tools/**");
	}

	/** The same for patients who verified their phone number on the hospital's website. */
	@Bean
	@Order(2)
	SecurityFilterChain patientChatSecurityFilterChain(HttpSecurity http, RSAKey jwtSigningKey,
			JwtProperties jwtProperties, ProblemResponses problems) throws Exception {
		return serviceTokenChain(ServiceTokens.AUDIENCE_PATIENT, ServiceTokens.SCOPE_PATIENT_CHAT, http, jwtSigningKey,
				jwtProperties, problems, "/api/v1/patient-chat/**", "/api/v1/my-care/**");
	}

	private static SecurityFilterChain serviceTokenChain(String audience, String scope, HttpSecurity http,
			RSAKey jwtSigningKey, JwtProperties jwtProperties, ProblemResponses problems, String... paths) throws Exception {
		AuthenticationEntryPoint entryPoint = ProblemSecurityHandlers.authenticationEntryPoint(problems);
		AccessDeniedHandler accessDeniedHandler = ProblemSecurityHandlers.accessDeniedHandler(problems);
		JwtDecoder decoder = JwtConfig.decoderFor(audience, jwtSigningKey, jwtProperties);
		http.securityMatcher(paths)
			.headers(SecurityConfig::headers)
			.cors(cors -> {
			})
			.csrf(csrf -> csrf.disable())
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.requestCache(cache -> cache.disable())
			.authorizeHttpRequests(
					auth -> auth.anyRequest().hasAuthority("SCOPE_" + scope))
			.oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.decoder(decoder)
				.jwtAuthenticationConverter(new JwtAuthenticationConverter())) // scope -> SCOPE_*, not roles
				.authenticationEntryPoint(entryPoint)
				.accessDeniedHandler(accessDeniedHandler))
			.exceptionHandling(
					exceptions -> exceptions.authenticationEntryPoint(entryPoint).accessDeniedHandler(accessDeniedHandler))
			.addFilterAfter(new TenantContextFilter(problems), BearerTokenAuthenticationFilter.class);
		return http.build();
	}

	@Bean
	SecurityFilterChain apiSecurityFilterChain(HttpSecurity http, NivaSecurityProperties properties,
			JwtAuthenticationConverter jwtAuthenticationConverter, ProblemResponses problems,
			AccessRevocation revocation) throws Exception {
		AuthenticationEntryPoint entryPoint = ProblemSecurityHandlers.authenticationEntryPoint(problems);
		AccessDeniedHandler accessDeniedHandler = ProblemSecurityHandlers.accessDeniedHandler(problems);
		http.headers(SecurityConfig::headers)
			.csrf(csrf -> csrf.disable()) // stateless bearer tokens; refresh cookie is SameSite=Strict
			.cors(cors -> {
			})
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.httpBasic(basic -> basic.disable())
			.formLogin(form -> form.disable())
			.logout(logout -> logout.disable())
			.requestCache(cache -> cache.disable())
			.authorizeHttpRequests(auth -> {
				// Ends a stream of server-sent events whose request was already authorized.
				auth.dispatcherTypeMatchers(DispatcherType.ASYNC)
					.permitAll()
					.requestMatchers(HttpMethod.POST, PUBLIC_AUTH_ENDPOINTS)
					.permitAll()
					.requestMatchers("/api/v1/public/**") // for visitors of a hospital's website
					.permitAll()
					// Twilio and Telegram: each request is checked by its signature or secret.
					.requestMatchers(HttpMethod.POST, "/api/v1/webhooks/**")
					.permitAll()
					.requestMatchers(HttpMethod.GET, "/.well-known/jwks.json")
					.permitAll()
					.requestMatchers("/actuator/health/**", "/actuator/info", "/error")
					.permitAll()
					.requestMatchers("/internal/**")
					.denyAll();
				if (properties.publicApiDocs()) {
					auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
				}
				auth.anyRequest().authenticated();
			})
			.oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
				.authenticationEntryPoint(entryPoint)
				.accessDeniedHandler(accessDeniedHandler))
			.exceptionHandling(
					exceptions -> exceptions.authenticationEntryPoint(entryPoint).accessDeniedHandler(accessDeniedHandler))
			.addFilterAfter(new RevocationFilter(revocation, entryPoint), BearerTokenAuthenticationFilter.class)
			.addFilterAfter(new TenantContextFilter(problems), RevocationFilter.class);
		return http.build();
	}

	/**
	 * In addition to Spring Security's defaults (nosniff, no-store, X-Frame-Options, and HSTS over HTTPS).
	 * Responses are data, so a browser that shows one must not run or load anything. Only Swagger UI, which
	 * is off in production, is a page.
	 */
	private static void headers(HeadersConfigurer<HttpSecurity> headers) {
		headers.referrerPolicy(policy -> policy.policy(ReferrerPolicy.NO_REFERRER))
			.addHeaderWriter((request, response) -> {
				if (!request.getRequestURI().startsWith("/swagger-ui")) {
					response.setHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");
				}
			});
	}

	@Bean
	JwtAuthenticationConverter jwtAuthenticationConverter() {
		JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
		authorities.setAuthoritiesClaimName(JwtClaims.ROLES);
		authorities.setAuthorityPrefix("ROLE_");
		JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
		converter.setJwtGrantedAuthoritiesConverter(authorities);
		return converter;
	}

	@Bean
	CorsConfigurationSource corsConfigurationSource(NivaSecurityProperties properties) {
		CorsConfiguration config = new CorsConfiguration();
		config.setAllowedOrigins(properties.cors().allowedOrigins());
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", CorrelationIdFilter.HEADER));
		config.setExposedHeaders(List.of(CorrelationIdFilter.HEADER));
		config.setAllowCredentials(true); // needed for the refresh-token cookie
		config.setMaxAge(3600L);
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", config);
		return source;
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

}
