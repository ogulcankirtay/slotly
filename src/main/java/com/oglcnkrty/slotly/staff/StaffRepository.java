package com.oglcnkrty.slotly.staff;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffRepository extends JpaRepository<Staff, Long> {

	@EntityGraph(attributePaths = "workingHours")
	List<Staff> findByBusinessIdOrderByNameAsc(Long businessId);

	@EntityGraph(attributePaths = "workingHours")
	List<Staff> findByBusinessIdAndIdIn(Long businessId, Collection<Long> ids);

	Optional<Staff> findByIdAndBusinessId(Long id, Long businessId);

	Optional<Staff> findByIcalToken(String icalToken);

	long countByBusinessIdAndIdIn(Long businessId, Collection<Long> ids);
}
