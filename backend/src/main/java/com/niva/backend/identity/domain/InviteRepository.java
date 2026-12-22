package com.niva.backend.identity.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.shared.security.Role;
import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InviteRepository extends JpaRepository<Invite, UUID> {

	Optional<Invite> findByTokenHash(String tokenHash);

	/** Locks the row so an invite cannot be accepted twice, or accepted while being revoked. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from Invite i where i.id = :id")
	Optional<Invite> findByIdForUpdate(@Param("id") UUID id);

	@Query("select count(i) > 0 from Invite i where i.hospitalId = :hospitalId and i.email = :email "
			+ "and i.acceptedAt is null and i.revokedAt is null")
	boolean existsOpen(@Param("hospitalId") UUID hospitalId, @Param("email") String email);

	List<Invite> findByHospitalIdAndRoleInOrderByCreatedAtDesc(UUID hospitalId, List<Role> roles);

}
