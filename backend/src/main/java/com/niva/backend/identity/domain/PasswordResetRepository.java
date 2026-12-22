package com.niva.backend.identity.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetRepository extends JpaRepository<PasswordReset, UUID> {

	/** Locks the row so a link can't be used twice at the same moment. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<PasswordReset> findByTokenHash(String tokenHash);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from PasswordReset r where r.id = :id")
	Optional<PasswordReset> findByIdForUpdate(@Param("id") UUID id);

	/** Every open request of the user, so that older links stop working too. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update PasswordReset r set r.usedAt = :now where r.userId = :userId and r.usedAt is null")
	int closeAllOfUser(@Param("userId") UUID userId, @Param("now") Instant now);

	@Modifying
	@Query("delete from PasswordReset r where r.expiresAt <= :cutoff")
	int deleteExpiredBefore(@Param("cutoff") Instant cutoff);

}
