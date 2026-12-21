/**
 * Department management: clinical departments of a hospital (for example Cardiology,
 * Orthopaedics), used to organise doctors and route appointment requests.
 * <p>
 * Owns: {@code departments} (tenant-owned).
 */
@ApplicationModule(displayName = "Department Management", allowedDependencies = "shared")
package com.niva.backend.department;

import org.springframework.modulith.ApplicationModule;
