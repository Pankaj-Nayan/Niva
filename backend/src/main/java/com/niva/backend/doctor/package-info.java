/**
 * Doctor management: doctor profiles, their department, and their weekly availability, which
 * appointment slots are derived from. A doctor may be linked to a login account by user id.
 * <p>
 * Owns: {@code doctors}, {@code doctor_schedules} (tenant-owned).
 */
@ApplicationModule(displayName = "Doctor Management", allowedDependencies = { "shared", "department" })
package com.niva.backend.doctor;

import org.springframework.modulith.ApplicationModule;
