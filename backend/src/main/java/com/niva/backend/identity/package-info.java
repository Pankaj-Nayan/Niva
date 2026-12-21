/**
 * Identity and access management: user accounts, credentials, roles, and the JWT
 * access/refresh-token lifecycle.
 * <p>
 * A user account belongs to exactly one hospital, except platform admins, who have none. Accounts
 * are provisioned, never self-registered: the bootstrap platform admin at startup, and later by
 * administrators.
 * <p>
 * Sub-packages are internal. Other modules identify the caller only through the verified JWT
 * ({@code sub} = user id, {@code roles}, {@code hospital_id}) and the {@code TenantContext}.
 */
@ApplicationModule(displayName = "Identity and Access Management", allowedDependencies = "shared")
package com.niva.backend.identity;

import org.springframework.modulith.ApplicationModule;
