package com.oglcnkrty.slotly.catalog;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ServiceOfferingRepository extends JpaRepository<ServiceOffering, Long> {

	List<ServiceOffering> findByBusinessIdOrderByNameAsc(Long businessId);

	List<ServiceOffering> findByBusinessIdAndActiveTrueOrderByNameAsc(Long businessId);

	Optional<ServiceOffering> findByIdAndBusinessId(Long id, Long businessId);

	@Query("select s.id from ServiceOffering s join s.staffIds staffId where staffId = :staffId order by s.id")
	List<Long> findIdsByStaffId(Long staffId);
}
