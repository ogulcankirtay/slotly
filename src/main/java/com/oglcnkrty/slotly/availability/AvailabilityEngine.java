package com.oglcnkrty.slotly.availability;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.zone.ZoneOffsetTransition;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Computes bookable start times. A pure function of its inputs: no Spring, no database,
 * no clock of its own ("now" is a parameter), so every rule is unit-testable in isolation
 * and the same code answers both "which slots can I show?" and "is this booking valid?".
 *
 * <h2>Time model</h2>
 * Working hours and time off are entered in the business's local wall-clock time; existing
 * appointments are absolute instants. Everything is converted to {@link Instant}s for the
 * actual overlap arithmetic, which makes DST days fall out naturally:
 * <ul>
 * <li>Candidate start times are the local times on the slot grid (00:00, 00:15, ...).
 * A local time that does not exist (spring-forward gap) is skipped; one that exists twice
 * (fall-back overlap) yields two candidates, one per offset.</li>
 * <li>A working interval covers the real time between its local start and end. A boundary
 * inside a gap snaps to the transition instant; in an overlap the start takes the earlier
 * and the end the later offset, so the interval is the longest contiguous stretch.</li>
 * </ul>
 *
 * <h2>Booking rules</h2>
 * A start time {@code s} is bookable for a staff member when
 * <ul>
 * <li>the date is between today and today + max days ahead (business time zone),</li>
 * <li>{@code s >= now + min notice},</li>
 * <li>{@code [s, s + duration)} lies inside one working interval and touches no time off,</li>
 * <li>{@code [s, s + duration + buffer)} overlaps no existing appointment's blocked range.</li>
 * </ul>
 * The buffer may run past closing time (cleaning up after the last client is fine), but it
 * may not run into the next appointment. That last rule is exactly the database exclusion
 * constraint on {@code tstzrange(starts_at, blocked_until)}, so whatever the engine offers
 * the database accepts, unless someone else books it first.
 */
public final class AvailabilityEngine {

	private AvailabilityEngine() {
	}

	/** The business's booking rules. */
	public record Rules(int slotStepMinutes, int minNoticeMinutes, int maxDaysAhead) {

		public Rules {
			if (slotStepMinutes <= 0) {
				throw new IllegalArgumentException("slotStepMinutes must be positive");
			}
		}
	}

	/**
	 * One weekly working interval in local time. An end of 00:00 means midnight at the end
	 * of the day.
	 */
	public record WorkingHours(DayOfWeek day, LocalTime start, LocalTime end) {

		public WorkingHours {
			Objects.requireNonNull(day);
			if (!end.equals(LocalTime.MIDNIGHT) && !start.isBefore(end)) {
				throw new IllegalArgumentException("start must be before end: " + start + "-" + end);
			}
		}

		LocalDateTime endOn(LocalDate date) {
			return end.equals(LocalTime.MIDNIGHT) ? date.plusDays(1).atStartOfDay() : date.atTime(end);
		}
	}

	/** A continuous local period during which the staff member is away: {@code [start, end)}. */
	public record TimeOff(LocalDateTime start, LocalDateTime end) {
	}

	/** An existing appointment: {@code [start, blockedUntil)}, buffer included. */
	public record Busy(Instant start, Instant blockedUntil) {
	}

	public record StaffCalendar(long staffId, List<WorkingHours> weeklyHours, List<TimeOff> timeOff, List<Busy> busy) {

		public StaffCalendar {
			weeklyHours = List.copyOf(weeklyHours);
			timeOff = List.copyOf(timeOff);
			busy = List.copyOf(busy);
		}
	}

	public record Query(ZoneId zone, Rules rules, Duration duration, Duration bufferAfter, LocalDate date,
			Instant now) {

		public Query {
			if (duration.isNegative() || duration.isZero()) {
				throw new IllegalArgumentException("duration must be positive");
			}
			if (bufferAfter.isNegative()) {
				throw new IllegalArgumentException("bufferAfter must not be negative");
			}
		}
	}

	/** A bookable start time and the staff members who are free for it (sorted by id). */
	public record Slot(Instant start, Instant end, List<Long> staffIds) {
	}

	record Interval(Instant start, Instant end) {

		boolean overlaps(Instant otherStart, Instant otherEnd) {
			return start.isBefore(otherEnd) && otherStart.isBefore(end);
		}

		boolean contains(Instant from, Instant to) {
			return !from.isBefore(start) && !to.isAfter(end);
		}

		long minutes() {
			return Duration.between(start, end).toMinutes();
		}
	}

	/** Bookable start times of one staff member, ascending. */
	public static List<Instant> startTimes(Query query, StaffCalendar staff) {
		if (!withinBookingWindow(query)) {
			return List.of();
		}
		List<Interval> windows = workingWindows(query.zone(), staff, query.date());
		if (windows.isEmpty()) {
			return List.of();
		}
		List<Interval> away = timeOff(query.zone(), staff);
		Instant earliest = query.now().plus(Duration.ofMinutes(query.rules().minNoticeMinutes()));

		List<Instant> result = new ArrayList<>();
		for (Instant start : candidates(query.zone(), query.date(), query.rules().slotStepMinutes())) {
			Instant end = start.plus(query.duration());
			Instant blockedUntil = end.plus(query.bufferAfter());
			if (start.isBefore(earliest)) {
				continue;
			}
			if (windows.stream().noneMatch(w -> w.contains(start, end))) {
				continue;
			}
			if (away.stream().anyMatch(t -> t.overlaps(start, end))) {
				continue;
			}
			if (staff.busy().stream().anyMatch(b -> start.isBefore(b.blockedUntil()) && b.start().isBefore(blockedUntil))) {
				continue;
			}
			result.add(start);
		}
		return result;
	}

	/**
	 * The "any staff" view: the union of all staff members' start times, each listing who is
	 * free then.
	 */
	public static List<Slot> slots(Query query, List<StaffCalendar> staff) {
		Map<Instant, List<Long>> byStart = new TreeMap<>();
		staff.stream().sorted(Comparator.comparingLong(StaffCalendar::staffId)).forEach(calendar -> {
			for (Instant start : startTimes(query, calendar)) {
				byStart.computeIfAbsent(start, k -> new ArrayList<>()).add(calendar.staffId());
			}
		});
		return byStart.entrySet().stream()
			.map(e -> new Slot(e.getKey(), e.getKey().plus(query.duration()), List.copyOf(e.getValue())))
			.toList();
	}

	/** Whether {@code start} is one of the staff member's bookable start times. */
	public static boolean isBookable(Query query, StaffCalendar staff, Instant start) {
		return startTimes(query, staff).contains(start);
	}

	/**
	 * Minutes the staff member is scheduled to work between two local dates (inclusive),
	 * time off subtracted. Used for utilisation statistics.
	 */
	public static long workingMinutes(ZoneId zone, StaffCalendar staff, LocalDate from, LocalDate toInclusive) {
		List<Interval> away = timeOff(zone, staff);
		long total = 0;
		for (LocalDate date = from; !date.isAfter(toInclusive); date = date.plusDays(1)) {
			for (Interval window : subtract(workingWindows(zone, staff, date), away)) {
				total += window.minutes();
			}
		}
		return total;
	}

	private static boolean withinBookingWindow(Query query) {
		LocalDate today = LocalDate.ofInstant(query.now(), query.zone());
		return !query.date().isBefore(today) && !query.date().isAfter(today.plusDays(query.rules().maxDaysAhead()));
	}

	/** Local grid times of the day as instants: gaps skipped, overlaps counted twice. */
	static List<Instant> candidates(ZoneId zone, LocalDate date, int stepMinutes) {
		TreeSet<Instant> result = new TreeSet<>();
		for (int minute = 0; minute < 24 * 60; minute += stepMinutes) {
			LocalDateTime local = date.atTime(minute / 60, minute % 60);
			for (ZoneOffset offset : zone.getRules().getValidOffsets(local)) {
				result.add(local.toInstant(offset));
			}
		}
		return List.copyOf(result);
	}

	static List<Interval> workingWindows(ZoneId zone, StaffCalendar staff, LocalDate date) {
		DayOfWeek day = date.getDayOfWeek();
		return staff.weeklyHours().stream()
			.filter(h -> h.day() == day)
			.map(h -> new Interval(startOf(zone, date.atTime(h.start())), endOf(zone, h.endOn(date))))
			.filter(i -> i.start().isBefore(i.end()))
			.sorted(Comparator.comparing(Interval::start))
			.toList();
	}

	private static List<Interval> timeOff(ZoneId zone, StaffCalendar staff) {
		return staff.timeOff().stream()
			.map(t -> new Interval(startOf(zone, t.start()), endOf(zone, t.end())))
			.filter(i -> i.start().isBefore(i.end()))
			.toList();
	}

	/** {@code windows} minus every {@code holes} interval. */
	static List<Interval> subtract(List<Interval> windows, List<Interval> holes) {
		List<Interval> current = new ArrayList<>(windows);
		for (Interval hole : holes) {
			List<Interval> next = new ArrayList<>();
			for (Interval w : current) {
				if (!w.overlaps(hole.start(), hole.end())) {
					next.add(w);
					continue;
				}
				if (w.start().isBefore(hole.start())) {
					next.add(new Interval(w.start(), hole.start()));
				}
				if (hole.end().isBefore(w.end())) {
					next.add(new Interval(hole.end(), w.end()));
				}
			}
			current = next;
		}
		return current;
	}

	/** First instant at or after the local time: gap snaps forward, overlap takes the earlier offset. */
	static Instant startOf(ZoneId zone, LocalDateTime local) {
		ZoneOffsetTransition transition = zone.getRules().getTransition(local);
		if (transition != null && transition.isGap()) {
			return transition.getInstant();
		}
		return local.atZone(zone).withEarlierOffsetAtOverlap().toInstant();
	}

	/** Last instant the local time stands for: gap snaps to the transition, overlap takes the later offset. */
	static Instant endOf(ZoneId zone, LocalDateTime local) {
		ZoneOffsetTransition transition = zone.getRules().getTransition(local);
		if (transition != null && transition.isGap()) {
			return transition.getInstant();
		}
		return local.atZone(zone).withLaterOffsetAtOverlap().toInstant();
	}
}
