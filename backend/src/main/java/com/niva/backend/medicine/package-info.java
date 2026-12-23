/**
 * Medicine reminders: what a doctor or nurse of the hospital told a patient to take and when, entered by
 * them. Patients see the reminders of their family and mark doses as taken; staff see which were. Nothing
 * here comes from the AI receptionist, which never sees these reminders and gives no advice about
 * medicines.
 * <p>
 * Owns: {@code medicine_reminders}, {@code medicine_doses_taken} (tenant-owned, personal data).
 */
@ApplicationModule(displayName = "Medicine Reminders", allowedDependencies = { "shared", "audit", "patient", "hospital" })
package com.niva.backend.medicine;

import org.springframework.modulith.ApplicationModule;
