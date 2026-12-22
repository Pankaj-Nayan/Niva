/**
 * Hospital information: texts that hospital admins have approved for patients, such as timings,
 * visiting rules and fees. The AI receptionist answers questions about the hospital only from them.
 * <p>
 * Owns: {@code knowledge_documents} (tenant-owned). Contains no personal data.
 */
@ApplicationModule(displayName = "Hospital Information", allowedDependencies = "shared")
package com.niva.backend.knowledge;

import org.springframework.modulith.ApplicationModule;
