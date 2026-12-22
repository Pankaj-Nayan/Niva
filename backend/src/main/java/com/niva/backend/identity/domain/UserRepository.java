package com.niva.backend.identity.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.shared.security.Role;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID> {

	/** Empty if the account doesn't exist or is disabled. Runs on every request. */
	@Query("select u.tokenVersion from User u where u.id = :id and u.status = UserStatus.ACTIVE")
	Optional<Integer> findActiveTokenVersion(@Param("id") UUID id);

	Optional<User> findByEmail(String normalizedEmail);

	boolean existsByEmail(String normalizedEmail);

	boolean existsByRole(Role role);

	/** Accounts are not tenant-filtered, so the hospital is always an explicit argument. */
	Optional<User> findByIdAndHospitalId(UUID id, UUID hospitalId);

	List<User> findByIdInAndHospitalId(Collection<UUID> ids, UUID hospitalId);

	List<User> findByHospitalIdOrderByDisplayName(UUID hospitalId);

}
