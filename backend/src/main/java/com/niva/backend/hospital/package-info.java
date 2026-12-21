/**
 * Hospital management: the tenant registry. A hospital is the unit of data isolation. Every
 * tenant-owned row in every module carries its {@code hospital_id}.
 * <p>
 * Owns: hospitals (identity, status, time zone, contact settings).
 * Planned API (base package): hospital lookup/status for other modules, platform-admin management
 * endpoints.
 */
@ApplicationModule(displayName = "Hospital Management", allowedDependencies = "shared")
package com.niva.backend.hospital;

import org.springframework.modulith.ApplicationModule;
