package com.niva.backend.receptionist.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CareDutyRepository extends JpaRepository<CareDuty, UUID> {

	Optional<CareDuty> findByUserId(UUID userId);

	List<CareDuty> findAllByOrderBySince();

}
