/**
 * Identity module: user accounts, credentials, and the JWT access/refresh token lifecycle.
 * <p>
 * Sub-packages are internal. Other modules identify the caller only through the verified JWT
 * ({@code sub} = user id, {@code roles}) and must not reach into this module's types.
 */
@ApplicationModule(displayName = "Identity")
package com.niva.backend.identity;

import org.springframework.modulith.ApplicationModule;
