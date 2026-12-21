package com.niva.backend.shared.tenancy;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The tenant (hospital) the current unit of work runs for, bound with a {@link ScopedValue}.
 * <p>
 * Bound per HTTP request by {@code TenantContextFilter} from the verified JWT. Code running
 * outside a request (scheduled jobs, event listeners on other threads) must bind a scope
 * explicitly with {@link #runAs} / {@link #callAs}. Without a scope, tenant-owned data is
 * invisible: the Hibernate tenant filter fails closed.
 */
public final class TenantContext {

	private static final ScopedValue<TenantScope> CURRENT = ScopedValue.newInstance();

	private TenantContext() {
	}

	/** The bound scope, if any. */
	public static Optional<TenantScope> current() {
		return CURRENT.isBound() ? Optional.of(CURRENT.get()) : Optional.empty();
	}

	/** The current hospital, empty for platform scope or when no scope is bound. */
	public static Optional<UUID> currentHospitalId() {
		return current().map(TenantScope::hospitalId);
	}

	/** The current hospital; throws {@link MissingTenantException} if there is none. */
	public static UUID requireHospitalId() {
		return currentHospitalId().orElseThrow(MissingTenantException::new);
	}

	public static boolean isPlatformScope() {
		return current().map(TenantScope::platform).orElse(false);
	}

	public static void runAs(TenantScope scope, Runnable task) {
		ScopedValue.where(CURRENT, Objects.requireNonNull(scope)).run(task);
	}

	public static <T, X extends Throwable> T callAs(TenantScope scope, ScopedValue.CallableOp<T, X> task) throws X {
		return ScopedValue.where(CURRENT, Objects.requireNonNull(scope)).call(task);
	}

	/**
	 * A hospital scope ({@code hospitalId} set) or the platform scope (all tenants, for platform
	 * administration only).
	 */
	public record TenantScope(UUID hospitalId, boolean platform) {

		public TenantScope {
			if (platform == (hospitalId != null)) {
				throw new IllegalArgumentException("Exactly one of hospitalId or platform must be set");
			}
		}

		public static TenantScope hospital(UUID hospitalId) {
			return new TenantScope(Objects.requireNonNull(hospitalId), false);
		}

		public static TenantScope platformWide() {
			return new TenantScope(null, true);
		}

	}

}
