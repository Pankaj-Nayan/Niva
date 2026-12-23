package com.niva.backend.blood.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.niva.backend.blood.BloodGroup;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BloodDonorRepository extends JpaRepository<BloodDonor, UUID> {

	Optional<BloodDonor> findOneById(UUID id);

	Optional<BloodDonor> findByPhone(String phone);

	/** Active donors; null matches any. */
	@Query("select d from BloodDonor d where d.withdrawnAt is null "
			+ "and (:group is null or d.bloodGroup = :group) and (:district is null or lower(d.district) = lower(:district)) "
			+ "order by d.registeredAt")
	List<BloodDonor> findActive(@Param("group") BloodGroup group, @Param("district") String district);

	@Query("select d from BloodDonor d where (:group is null or d.bloodGroup = :group) order by d.withdrawnAt nulls first, d.fullName")
	List<BloodDonor> findAllForStaff(@Param("group") BloodGroup group);

}
