package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientDeviceRepository extends JpaRepository<PatientDevice, UUID> {

	/** Locked, so that a token used twice at the same time isn't exchanged twice. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select d from PatientDevice d where d.id = :id")
	Optional<PatientDevice> findForUpdate(@Param("id") UUID id);

	@Query("select count(d) > 0 from PatientDevice d where d.id = :id and d.expiresAt > :now")
	boolean isSignedIn(@Param("id") UUID id, @Param("now") Instant now);

	List<PatientDevice> findByPhoneOrderByLastUsedAtDesc(String phone);

	@Modifying
	@Query("delete from PatientDevice d where d.phone = :phone")
	void deleteOf(@Param("phone") String phone);

	/** Covers all hospitals. */
	@Modifying
	@NativeQuery("delete from patient_devices where expires_at <= :now")
	int deleteExpired(@Param("now") Instant now);

}
