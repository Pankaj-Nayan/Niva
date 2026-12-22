package com.niva.backend.audit;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Names of patients of the current hospital, implemented by the module that owns them. Unknown ids are left out. */
public interface PatientNames {

	Map<UUID, String> namesOf(Collection<UUID> ids);

}
