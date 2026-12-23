package com.niva.backend.receptionist.domain;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CareCaseEventRepository extends JpaRepository<CareCaseEvent, UUID> {

	List<CareCaseEvent> findByCaseIdOrderByAtAscIdAsc(UUID caseId);

}
