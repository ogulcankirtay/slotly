package com.oglcnkrty.slotly.stats;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.oglcnkrty.slotly.availability.AvailabilityEngine;
import com.oglcnkrty.slotly.booking.Appointment;
import com.oglcnkrty.slotly.booking.AppointmentRepository;
import com.oglcnkrty.slotly.booking.AppointmentStatus;
import com.oglcnkrty.slotly.business.Business;
import com.oglcnkrty.slotly.business.BusinessAccess;
import com.oglcnkrty.slotly.common.BadRequestException;
import com.oglcnkrty.slotly.staff.Staff;
import com.oglcnkrty.slotly.staff.StaffRepository;
import com.oglcnkrty.slotly.staff.TimeOff;
import com.oglcnkrty.slotly.staff.TimeOffRepository;
import com.oglcnkrty.slotly.stats.DashboardStats.Money;
import com.oglcnkrty.slotly.stats.DashboardStats.StaffUtilization;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes dashboard figures in memory. A small business has at most a few thousand
 * appointments in a quarter, so one indexed range query plus a pass in Java is simpler to
 * read and test than a stack of SQL aggregates, and cheap enough.
 */
@Service
class DashboardService {

	private static final int MAX_RANGE_DAYS = 366;

	private final BusinessAccess access;
	private final AppointmentRepository appointments;
	private final StaffRepository staff;
	private final TimeOffRepository timeOff;
	private final Clock clock;

	DashboardService(BusinessAccess access, AppointmentRepository appointments, StaffRepository staff,
			TimeOffRepository timeOff, Clock clock) {
		this.access = access;
		this.appointments = appointments;
		this.staff = staff;
		this.timeOff = timeOff;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	DashboardStats stats(long userId, long businessId, LocalDate from, LocalDate to) {
		Business business = access.owned(userId, businessId);
		if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
			throw new BadRequestException("Date range must be ascending and at most " + MAX_RANGE_DAYS + " days");
		}
		ZoneId zone = business.zone();
		Instant now = clock.instant();
		List<Appointment> all = appointments.findForBusiness(business.getId(), from.atStartOfDay(zone).toInstant(),
				to.plusDays(1).atStartOfDay(zone).toInstant(), null);

		Map<AppointmentStatus, Long> byStatus = new EnumMap<>(AppointmentStatus.class);
		Map<DayOfWeek, Long> byWeekday = new EnumMap<>(DayOfWeek.class);
		for (DayOfWeek day : DayOfWeek.values()) {
			byWeekday.put(day, 0L);
		}
		List<Long> byHour = new ArrayList<>(Collections.nCopies(24, 0L));
		Map<String, BigDecimal> revenue = new TreeMap<>();
		Map<Long, Long> bookedMinutes = new HashMap<>();

		for (Appointment a : all) {
			byStatus.merge(a.getStatus(), 1L, Long::sum);
			if (a.getStatus() == AppointmentStatus.CANCELLED) {
				continue;
			}
			ZonedDateTime local = a.getStartsAt().atZone(zone);
			byWeekday.merge(local.getDayOfWeek(), 1L, Long::sum);
			byHour.set(local.getHour(), byHour.get(local.getHour()) + 1);
			// a no-show still occupied the chair
			bookedMinutes.merge(a.getStaffId(), a.duration().toMinutes(), Long::sum);
			boolean upcoming = a.getStatus() == AppointmentStatus.CONFIRMED && !a.getStartsAt().isBefore(now);
			if (a.getStatus() == AppointmentStatus.COMPLETED || upcoming) {
				revenue.merge(a.getCurrency(), a.getPrice(), BigDecimal::add);
			}
		}

		long bookings = all.size();
		long completed = byStatus.getOrDefault(AppointmentStatus.COMPLETED, 0L);
		long noShows = byStatus.getOrDefault(AppointmentStatus.NO_SHOW, 0L);
		long cancellations = byStatus.getOrDefault(AppointmentStatus.CANCELLED, 0L);

		return new DashboardStats(from, to, business.getTimezone(), bookings,
				byStatus.getOrDefault(AppointmentStatus.CONFIRMED, 0L), completed, noShows, cancellations,
				ratio(noShows, completed + noShows), ratio(cancellations, bookings),
				revenue.entrySet().stream().map(e -> new Money(e.getKey(), e.getValue())).toList(),
				busiest(byWeekday), busiestHour(byHour), byWeekday, byHour,
				utilization(business, from, to, bookedMinutes));
	}

	private List<StaffUtilization> utilization(Business business, LocalDate from, LocalDate to,
			Map<Long, Long> bookedMinutes) {
		List<Staff> members = staff.findByBusinessIdOrderByNameAsc(business.getId()).stream()
			.filter(s -> s.isActive() || bookedMinutes.containsKey(s.getId()))
			.toList();
		if (members.isEmpty()) {
			return List.of();
		}
		Map<Long, List<AvailabilityEngine.TimeOff>> away = new HashMap<>();
		for (TimeOff t : timeOff.findOverlapping(members.stream().map(Staff::getId).toList(), from, to)) {
			away.computeIfAbsent(t.getStaffId(), k -> new ArrayList<>()).add(t.toEngine());
		}
		return members.stream().map(s -> {
			var calendar = new AvailabilityEngine.StaffCalendar(s.getId(),
					s.getWorkingHours().stream().map(h -> h.toEngine()).toList(), away.getOrDefault(s.getId(), List.of()),
					List.of());
			long working = AvailabilityEngine.workingMinutes(business.zone(), calendar, from, to);
			long booked = bookedMinutes.getOrDefault(s.getId(), 0L);
			double percent = working == 0 ? 0 : round(100.0 * booked / working, 1);
			return new StaffUtilization(s.getId(), s.getName(), booked, working, percent);
		}).toList();
	}

	/** Ties go to the earlier day / hour. */
	private static DayOfWeek busiest(Map<DayOfWeek, Long> byWeekday) {
		DayOfWeek best = null;
		for (DayOfWeek day : DayOfWeek.values()) {
			if (byWeekday.get(day) > 0 && (best == null || byWeekday.get(day) > byWeekday.get(best))) {
				best = day;
			}
		}
		return best;
	}

	private static Integer busiestHour(List<Long> byHour) {
		Integer best = null;
		for (int hour = 0; hour < 24; hour++) {
			if (byHour.get(hour) > 0 && (best == null || byHour.get(hour) > byHour.get(best))) {
				best = hour;
			}
		}
		return best;
	}

	static double ratio(long part, long whole) {
		return whole == 0 ? 0 : round((double) part / whole, 4);
	}

	private static double round(double value, int places) {
		return BigDecimal.valueOf(value).setScale(places, RoundingMode.HALF_UP).doubleValue();
	}
}
