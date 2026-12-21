/**
 * Cross-cutting infrastructure (security, web error handling, common config).
 * <p>
 * Declared OPEN so business modules may use any of its sub-packages. Keep it small:
 * no business logic belongs here, and it must never depend on a business module.
 */
@ApplicationModule(displayName = "Shared", type = ApplicationModule.Type.OPEN)
package com.niva.backend.shared;

import org.springframework.modulith.ApplicationModule;
