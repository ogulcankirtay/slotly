package com.oglcnkrty.slotly.availability;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.oglcnkrty.slotly.availability.AvailabilityEngine.Busy;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.Query;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.Rules;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.Slot;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.StaffCalendar;
import com.oglcnkrty.slotly.booking.Appointment;
import com.oglcnkrty.slotly.booking.AppointmentRepository;
import com.oglcnkrty.slotly.business.Business;
import com.oglcnkrty.slotly.catalog.ServiceOffering;
import com.oglcnkrty.slotly.common.BadRequestException;
import com.oglcnkrty.slotly.staff.Staff;
import com.oglcnkrty.slotly.staff.StaffRepository;
import com.oglcnkrty.slotly.staff.TimeOff;
import com.oglcnkrty.slotly.staff.TimeOffRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads what the {@link AvailabilityEngine} needs from the database and runs it.
 */
@Service
public class AvailabilityService {

	private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

	private final StaffRepository staff;
	private final TimeOffRepository timeOff;
	private final AppointmentRepository appointments;
	private final Clock clock;
	private final Timer computeTimer;

	AvailabilityService(StaffRepository staff, TimeOffRepository timeOff, AppointmentRepository appointments,
			Clock clock, MeterRegistry meters) {
		this.staff = staff;
		this.timeOff = timeOff;
		this.appointments = appointments;
		this.clock = clock;
		this.computeTimer = Timer.builder("slotly.availability.compute")
			.description("Time to load calendars and compute bookable slots")
			.register(meters);
	}

	public record DaySlots(LocalDate date, String timezone, Long serviceId, List<SlotView> slots) {
	}

	/**
	 * One slot as the booking page shows it: the instant plus its local wall-clock time
	 * ("HH:mm"). On a fall-back day the same local time can appear twice with different
	 * instants, so clients must book by {@code startsAt}, never by the local time.
	 */
	public record SlotView(Instant startsAt, Instant endsAt, String localTime, List<Long> staffIds) {
	}

	/**
	 * Slots for a service on a local date, for one staff member or (staffId null) everyone
	 * who performs the service.
	 */
	@Transactional(readOnly = true)
	public DaySlots slots(Business business, ServiceOffering service, LocalDate date, Long staffId, Rules rules) {
		return slots(business, service, date, staffId, rules, null);
	}

	/** Same as above, leaving one appointment out of the busy list (used when rescheduling it). */
	@Transactional(readOnly = true)
	public DaySlots slots(Business business, ServiceOffering service, LocalDate date, Long staffId, Rules rules,
			Long ignoreAppointmentId) {
		return computeTimer.record(() -> {
			Query query = query(business, service, date, rules);
			List<Slot> slots = AvailabilityEngine.slots(query,
					calendars(business, service, date, staffId, ignoreAppointmentId));
			ZoneId zone = business.zone();
			return new DaySlots(date, business.getTimezone(), service.getId(), slots.stream()
				.map(s -> new SlotView(s.start(), s.end(), HH_MM.format(s.start().atZone(zone)), s.staffIds()))
				.toList());
		});
	}

	public Query query(Business business, ServiceOffering service, LocalDate date, Rules rules) {
		return new Query(business.zone(), rules, service.duration(), service.bufferAfter(), date, clock.instant());
	}

	/**
	 * Calendars of the active staff who perform the service (optionally just one of them) for
	 * the given local date. {@code ignoreAppointmentId} leaves one appointment out of the busy
	 * list, so an appointment being rescheduled does not block its own neighbourhood.
	 */
	@Transactional(readOnly = true)
	public List<StaffCalendar> calendars(Business business, ServiceOffering service, LocalDate date, Long staffId,
			Long ignoreAppointmentId) {
		Collection<Long> candidates = staffId == null ? service.getStaffIds()
				: service.getStaffIds().contains(staffId) ? List.of(staffId) : List.of();
		if (staffId != null && candidates.isEmpty()) {
			throw new BadRequestException("This staff member does not perform the selected service");
		}
		if (candidates.isEmpty()) {
			return List.of();
		}
		List<Staff> members = staff.findByBusinessIdAndIdIn(business.getId(), candidates).stream()
			.filter(Staff::isActive)
			.toList();
		if (members.isEmpty()) {
			return List.of();
		}
		List<Long> ids = members.stream().map(Staff::getId).toList();
		ZoneId zone = business.zone();
		// one day of margin on each side covers DST shifts and long appointments from the night before
		Instant from = date.minusDays(1).atStartOfDay(zone).toInstant();
		Instant to = date.plusDays(2).atStartOfDay(zone).toInstant();

		Map<Long, List<Busy>> busy = new HashMap<>();
		for (Appointment a : appointments.findBusy(ids, from, to)) {
			if (!Objects.equals(a.getId(), ignoreAppointmentId)) {
				busy.computeIfAbsent(a.getStaffId(), k -> new ArrayList<>()).add(new Busy(a.getStartsAt(), a.getBlockedUntil()));
			}
		}
		Map<Long, List<AvailabilityEngine.TimeOff>> away = new HashMap<>();
		for (TimeOff t : timeOff.findOverlapping(ids, date.minusDays(1), date.plusDays(1))) {
			away.computeIfAbsent(t.getStaffId(), k -> new ArrayList<>()).add(t.toEngine());
		}
		return members.stream()
			.map(m -> new StaffCalendar(m.getId(),
					m.getWorkingHours().stream().map(h -> h.toEngine()).toList(),
					away.getOrDefault(m.getId(), List.of()),
					busy.getOrDefault(m.getId(), List.of())))
			.toList();
	}
}
