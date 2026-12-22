package com.niva.backend.department.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentRepository extends JpaRepository<Department, UUID> {

	Optional<Department> findOneById(UUID id);

	List<Department> findAllByOrderByName();

}
