/**
 * Doctor management: doctor profiles, their department, and their weekly availability, which
 * appointment slots are derived from. A doctor may be linked to a login account by user id.
 * <p>
 * Owns: {@code doctors}, {@code doctor_availability_rules}, {@code doctor_schedule_exceptions}
 * (tenant-owned). Bookings are supplied by the appointment module through {@code BookedTimes}.
 */
@ApplicationModule(displayName = "Doctor Management", 
		allowedDependencies = { "shared", "hospital", "identity", "department" })
package com.niva.backend.doctor;

import org.springframework.modulith.ApplicationModule;
