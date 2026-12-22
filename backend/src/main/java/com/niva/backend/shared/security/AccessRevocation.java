package com.niva.backend.shared.security;

import org.springframework.security.oauth2.jwt.Jwt;

/** Whether a user token that is still valid by itself may be used right now. Asked on every request. */
public interface AccessRevocation {

	/** The account and its hospital are active and the token is not outdated. */
	boolean allows(Jwt userToken);

}
