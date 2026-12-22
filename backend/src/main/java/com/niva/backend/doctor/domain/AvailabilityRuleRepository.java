package com.niva.backend.doctor.domain;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AvailabilityRuleRepository extends JpaRepository<AvailabilityRule, UUID> {

	List<AvailabilityRule> findByDoctorId(UUID doctorId);

	void deleteByDoctorId(UUID doctorId);

}
