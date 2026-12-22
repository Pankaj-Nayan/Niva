/**
 * Access trail: who viewed or changed the data of patients, for hospital admins. Other modules report
 * to it, so it depends on none of them. Names come from the modules that own them, through
 * {@link com.niva.backend.audit.StaffNames} and {@link com.niva.backend.audit.PatientNames}.
 * <p>
 * Owns: {@code access_log} (tenant-owned, append-only). What the AI receptionist did in detail is in
 * the {@code receptionist} module's own log.
 */
@ApplicationModule(displayName = "Access Trail", allowedDependencies = "shared")
package com.niva.backend.audit;

import org.springframework.modulith.ApplicationModule;
