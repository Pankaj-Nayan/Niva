package com.niva.backend.receptionist.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReceptionistSettingsRepository extends JpaRepository<ReceptionistSettings, UUID> {

	/** At most one row is visible per tenant. */
	@Query("select s from ReceptionistSettings s")
	Optional<ReceptionistSettings> findCurrent();

}
