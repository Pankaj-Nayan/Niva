package com.niva.backend.patient.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientRepository extends JpaRepository<Patient, UUID> {

	Optional<Patient> findOneById(UUID id);

	/** By the patient's own number; family members have none. */
	Optional<Patient> findByPhone(String phone);

	List<Patient> findByGuardianAndAnonymizedAtIsNullOrderByFullName(Patient guardian);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Patient p where p.id = :id")
	Optional<Patient> findByIdForUpdate(@Param("id") UUID id);

	/** Patterns are ready-made {@code LIKE} patterns with {@code !} as escape character. */
	/** Matches family members by the number that reaches them, too. */
	@Query("select p from Patient p left join p.guardian g where p.anonymizedAt is null and (p.fullName like :name escape '!' "
			+ "or (:phone is not null and (p.phone like :phone escape '!' or g.phone like :phone escape '!')))")
	Page<Patient> search(@Param("name") String namePattern, @Param("phone") String phonePattern, Pageable pageable);

}
