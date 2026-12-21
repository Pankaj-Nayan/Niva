/**
 * Patient management: patient records of a hospital (demographics, contact details, medical
 * record number). Patients are records, not login accounts.
 * <p>
 * Owns: {@code patients} (tenant-owned). Contains personal and health data: apply data
 * minimisation, and never log patient fields.
 */
@ApplicationModule(displayName = "Patient Management", allowedDependencies = "shared")
package com.niva.backend.patient;

import org.springframework.modulith.ApplicationModule;
