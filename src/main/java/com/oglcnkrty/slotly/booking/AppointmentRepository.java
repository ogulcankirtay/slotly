package com.oglcnkrty.slotly.booking;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

	Optional<Appointment> findByIdAndBusinessId(Long id, Long businessId);

	Optional<Appointment> findByManageTokenHash(String manageTokenHash);

	/** Confirmed appointments of these staff whose blocked range touches {@code [from, to)}. */
	@Query("""
			select a from Appointment a
			where a.staffId in :staffIds and a.status = com.oglcnkrty.slotly.booking.AppointmentStatus.CONFIRMED
			  and a.startsAt < :to and a.blockedUntil > :from""")
	List<Appointment> findBusy(Collection<Long> staffIds, Instant from, Instant to);

	@Query("""
			select a from Appointment a
			where a.businessId = :businessId and a.startsAt >= :from and a.startsAt < :to
			  and (:staffId is null or a.staffId = :staffId)
			order by a.startsAt, a.id""")
	List<Appointment> findForBusiness(Long businessId, Instant from, Instant to, Long staffId);

	@Query("""
			select a from Appointment a
			where a.staffId = :staffId and a.status = com.oglcnkrty.slotly.booking.AppointmentStatus.CONFIRMED
			  and a.startsAt >= :from
			order by a.startsAt""")
	List<Appointment> findUpcomingForStaff(Long staffId, Instant from, Limit limit);
}
