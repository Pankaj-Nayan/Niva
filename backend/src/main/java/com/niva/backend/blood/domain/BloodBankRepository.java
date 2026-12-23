package com.niva.backend.blood.domain;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BloodBankRepository extends JpaRepository<BloodBank, UUID> {

	List<BloodBank> findAllByOrderByDistrictAscNameAsc();

	/** Explicit, so that a bulk delete can never reach another hospital's list. */
	@Modifying
	@Query("delete from BloodBank b where b.hospitalId = :hospital")
	void deleteAllOf(@Param("hospital") UUID hospitalId);

}
