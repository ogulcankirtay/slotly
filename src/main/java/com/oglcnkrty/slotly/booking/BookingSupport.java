package com.oglcnkrty.slotly.booking;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;

import com.oglcnkrty.slotly.availability.AvailabilityEngine;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.Query;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.StaffCalendar;
import com.oglcnkrty.slotly.booking.BookingDtos.CustomerInfo;
import com.oglcnkrty.slotly.common.BadRequestException;
import com.oglcnkrty.slotly.common.DbErrors;
import com.oglcnkrty.slotly.common.SlotTakenException;
import com.oglcnkrty.slotly.common.UnprocessableException;
import com.oglcnkrty.slotly.config.SlotlyProperties;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * Steps shared by public, self-service and admin booking: slot validation against the
 * engine, staff selection and the write that the exclusion constraint guards.
 */
@Component
class BookingSupport {

	private final AppointmentRepository appointments;
	private final BookingMetrics metrics;
	private final SlotlyProperties properties;

	BookingSupport(AppointmentRepository appointments, BookingMetrics metrics, SlotlyProperties properties) {
		this.appointments = appointments;
		this.metrics = metrics;
		this.properties = properties;
	}

	/**
	 * Server-side re-validation: the client's chosen start time must be one the engine would
	 * offer right now. Picks the least busy of the free staff (fewest booked minutes that day,
	 * then lowest id, so the choice is deterministic).
	 *
	 * <p>A time that is free in principle but taken now answers 409; a time that could never
	 * be booked (outside working hours, off the slot grid, too soon) answers 422.
	 */
	long chooseStaff(Query query, List<StaffCalendar> calendars, Instant startsAt, ZoneId zone) {
		List<StaffCalendar> free = calendars.stream()
			.filter(c -> AvailabilityEngine.isBookable(query, c, startsAt))
			.toList();
		if (free.isEmpty()) {
			boolean freeIfNotBooked = calendars.stream()
				.map(c -> new StaffCalendar(c.staffId(), c.weeklyHours(), c.timeOff(), List.of()))
				.anyMatch(c -> AvailabilityEngine.isBookable(query, c, startsAt));
			if (freeIfNotBooked) {
				metrics.conflict();
				throw new SlotTakenException();
			}
			throw new UnprocessableException("The requested time is not bookable");
		}
		Instant dayStart = query.date().atStartOfDay(zone).toInstant();
		Instant dayEnd = query.date().plusDays(1).atStartOfDay(zone).toInstant();
		return free.stream()
			.min(Comparator.comparingLong((StaffCalendar c) -> bookedMinutes(c, dayStart, dayEnd))
				.thenComparingLong(StaffCalendar::staffId))
			.orElseThrow()
			.staffId();
	}

	private static long bookedMinutes(StaffCalendar calendar, Instant from, Instant to) {
		return calendar.busy().stream()
			.mapToLong(b -> {
				Instant start = b.start().isBefore(from) ? from : b.start();
				Instant end = b.blockedUntil().isAfter(to) ? to : b.blockedUntil();
				return end.isAfter(start) ? Duration.between(start, end).toMinutes() : 0;
			})
			.sum();
	}

	static LocalDate localDate(Instant instant, ZoneId zone) {
		return LocalDate.ofInstant(instant, zone);
	}

	/**
	 * Flushes the insert/update right away so a concurrent booking that won the race shows
	 * up here as the exclusion violation (SQLState 23P01) and becomes a clean 409.
	 */
	Appointment saveGuarded(Appointment appointment) {
		try {
			return appointments.saveAndFlush(appointment);
		}
		catch (DataAccessException e) {
			if (DbErrors.isExclusionViolation(e)) {
				metrics.conflict();
				throw new SlotTakenException();
			}
			throw e;
		}
	}

	static CustomerInfo normalize(CustomerInfo c) {
		String phone = blankToNull(c.phone());
		String email = blankToNull(c.email());
		if (phone == null && email == null) {
			throw new BadRequestException("A phone number or an e-mail address is required");
		}
		return new CustomerInfo(c.name().trim(), phone, email == null ? null : email.toLowerCase());
	}

	static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}

	String manageUrl(String token) {
		return properties.publicUrl() + "/manage/" + token;
	}
}
