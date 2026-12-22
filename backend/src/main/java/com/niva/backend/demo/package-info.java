/**
 * Sample data for trying Niva out: one hospital with departments, doctors, patients and
 * appointments, and a login for every role. Active only with the {@code demo} profile, which
 * cannot be combined with {@code prod}.
 * <p>
 * Owns no tables. It is the only code that writes other modules' tables directly, once, into a
 * database that does not have the demo hospital yet.
 */
@ApplicationModule(displayName = "Demo Data", allowedDependencies = "shared")
package com.niva.backend.demo;

import org.springframework.modulith.ApplicationModule;
