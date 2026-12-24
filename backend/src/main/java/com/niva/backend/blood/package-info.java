/**
 * Blood Finder: blood banks near the hospital, from a verified source file its admin imports, and
 * volunteer donors who agreed to be contacted. A donor's number is given to a caller with a verified
 * number only if the donor agreed to it, a few times a day at most, and every time is recorded.
 * <p>
 * Owns: {@code blood_banks}, {@code blood_donors}, {@code blood_contact_reveals} (tenant-owned; donors
 * are personal data).
 */
@ApplicationModule(displayName = "Blood Finder", allowedDependencies = { "shared", "hospital", "patient", "audit" })
package com.niva.backend.blood;

import org.springframework.modulith.ApplicationModule;
