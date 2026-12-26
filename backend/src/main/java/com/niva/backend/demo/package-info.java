/**
 * Sample data for trying Niva out: one hospital with departments, doctors, patients and
 * appointments, a login for every role, and a few patients visitors can become without a code
 * ({@link com.niva.backend.receptionist.DemoPatients}). Active only with the {@code demo} profile, which
 * cannot be combined with {@code prod}.
 * <p>
 * Owns no tables. It is the only code that writes other modules' tables directly, and only
 * at startup, for what the demo hospital lacks.
 */
@ApplicationModule(displayName = "Demo Data", allowedDependencies = { "shared", "receptionist" })
package com.niva.backend.demo;

import org.springframework.modulith.ApplicationModule;
