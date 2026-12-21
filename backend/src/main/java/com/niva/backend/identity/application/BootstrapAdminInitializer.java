package com.niva.backend.identity.application;

import com.niva.backend.identity.application.IdentityExceptions.EmailAlreadyRegisteredException;
import com.niva.backend.identity.application.IdentityProperties.BootstrapAdmin;
import com.niva.backend.shared.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Creates the first platform administrator at startup when
 * {@code niva.identity.bootstrap-admin.email} and {@code .password} are configured (env
 * {@code NIVA_BOOTSTRAP_ADMIN_EMAIL} / {@code NIVA_BOOTSTRAP_ADMIN_PASSWORD}). Idempotent: an
 * existing account with that email is left untouched, so the variables can stay set. Without
 * this, a fresh installation has no way to log in.
 */
@Component
class BootstrapAdminInitializer implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(BootstrapAdminInitializer.class);

	private final UserAccountService accounts;

	private final BootstrapAdmin settings;

	BootstrapAdminInitializer(UserAccountService accounts, IdentityProperties properties) {
		this.accounts = accounts;
		this.settings = properties.bootstrapAdmin();
	}

	@Override
	public void run(ApplicationArguments args) {
		if (!StringUtils.hasText(this.settings.email()) || !StringUtils.hasText(this.settings.password())) {
			return;
		}
		if (this.accounts.existsByEmail(this.settings.email())) {
			log.debug("Bootstrap platform admin already exists");
			return;
		}
		try {
			this.accounts.createAccount(this.settings.email(), this.settings.password(), this.settings.displayName(),
					Role.PLATFORM_ADMIN, null);
			log.info("Created bootstrap platform admin account");
		}
		catch (EmailAlreadyRegisteredException ex) {
			log.debug("Bootstrap platform admin was created concurrently by another instance");
		}
	}

}
