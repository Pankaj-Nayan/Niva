/**
 * Hospital management: the tenant registry. A hospital is the unit of data isolation. Every
 * tenant-owned row in every module carries its {@code hospital_id}.
 * <p>
 * Owns: hospitals (identity, status, time zone, contact settings).
 * API (base package): {@code HospitalDirectory} for lookups by other modules, and the
 * {@code HospitalOnboarded} event. Platform admins manage hospitals under
 * {@code /api/v1/platform/hospitals}.
 */
@ApplicationModule(displayName = "Hospital Management", allowedDependencies = "shared")
package com.niva.backend.hospital;

import org.springframework.modulith.ApplicationModule;
