package com.niva.backend.shared.tenancy;

import java.util.UUID;

import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;

/**
 * Feeds the current hospital into Hibernate's partitioned multi-tenancy. Every entity with an
 * {@code @TenantId} column is then filtered to that hospital on read and stamped with it on
 * insert, without any code in the modules.
 * <p>
 * Hibernate needs a non-null identifier, so two sentinels are used:
 * <ul>
 * <li>{@link #NO_TENANT}: no scope bound. Matches no rows, so access fails closed.</li>
 * <li>{@link #PLATFORM}: platform scope, treated as Hibernate's root tenant. No filter is
 * applied (platform administration only).</li>
 * </ul>
 */
public class HospitalTenantIdentifierResolver implements CurrentTenantIdentifierResolver<UUID> {

	public static final UUID NO_TENANT = new UUID(0L, 0L);

	public static final UUID PLATFORM = new UUID(-1L, -1L);

	@Override
	public UUID resolveCurrentTenantIdentifier() {
		return TenantContext.current().map(HospitalTenantIdentifierResolver::identifierOf).orElse(NO_TENANT);
	}

	@Override
	public boolean validateExistingCurrentSessions() {
		return true;
	}

	@Override
	public boolean isRoot(UUID tenantId) {
		return PLATFORM.equals(tenantId);
	}

	private static UUID identifierOf(TenantScope scope) {
		return scope.platform() ? PLATFORM : scope.hospitalId();
	}

}
