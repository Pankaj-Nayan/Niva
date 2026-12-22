package com.niva.backend.identity.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.shared.security.Role;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, UUID> {

	Optional<User> findByEmail(String normalizedEmail);

	boolean existsByEmail(String normalizedEmail);

	boolean existsByRole(Role role);

	/** Accounts are not tenant-filtered, so the hospital is always an explicit argument. */
	Optional<User> findByIdAndHospitalId(UUID id, UUID hospitalId);

	List<User> findByHospitalIdOrderByDisplayName(UUID hospitalId);

}
