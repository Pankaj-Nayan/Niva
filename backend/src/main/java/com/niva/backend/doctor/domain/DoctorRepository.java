package com.niva.backend.doctor.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DoctorRepository extends JpaRepository<Doctor, UUID> {

	Optional<Doctor> findOneById(UUID id);

	Optional<Doctor> findByUserId(UUID userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select d from Doctor d where d.id = :id")
	Optional<Doctor> findByIdForUpdate(@Param("id") UUID id);

	@Query("select d from Doctor d where (:departmentId is null or d.departmentId = :departmentId) "
			+ "and (:active is null or d.active = :active) order by d.fullName")
	List<Doctor> search(@Param("departmentId") UUID departmentId, @Param("active") Boolean active);

}
