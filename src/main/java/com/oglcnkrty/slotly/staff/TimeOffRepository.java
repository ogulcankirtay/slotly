package com.oglcnkrty.slotly.staff;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TimeOffRepository extends JpaRepository<TimeOff, Long> {

	List<TimeOff> findByStaffIdOrderByStartDateAsc(Long staffId);

	Optional<TimeOff> findByIdAndStaffId(Long id, Long staffId);

	/** Time off of the given staff touching the local date range {@code [from, to]}. */
	@Query("""
			select t from TimeOff t
			where t.staffId in :staffIds and t.startDate <= :to and t.endDate >= :from""")
	List<TimeOff> findOverlapping(Collection<Long> staffIds, LocalDate from, LocalDate to);
}
