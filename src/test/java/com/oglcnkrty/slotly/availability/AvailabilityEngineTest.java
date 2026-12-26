package com.oglcnkrty.slotly.availability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;

import com.oglcnkrty.slotly.availability.AvailabilityEngine.Busy;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.Query;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.Rules;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.Slot;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.StaffCalendar;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.TimeOff;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.WorkingHours;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class AvailabilityEngineTest {

	static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");
	static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

	/** A Monday. */
	static final LocalDate MONDAY = LocalDate.of(2027, 3, 1);

	/** Europe/Berlin springs forward: 02:00 CET becomes 03:00 CEST. */
	static final LocalDate SPRING_FORWARD = LocalDate.of(2027, 3, 28);

	/** Europe/Berlin falls back: 03:00 CEST becomes 02:00 CET, so 02:00-03:00 happens twice. */
	static final LocalDate FALL_BACK = LocalDate.of(2027, 10, 31);

	static final Rules NO_LIMITS = new Rules(15, 0, 365);

	// ---------------------------------------------------------------- helpers

	static WorkingHours hours(DayOfWeek day, String start, String end) {
		return new WorkingHours(day, LocalTime.parse(start), LocalTime.parse(end));
	}

	static StaffCalendar staff(long id, List<WorkingHours> hours) {
		return new StaffCalendar(id, hours, List.of(), List.of());
	}

	static StaffCalendar staff(long id, List<WorkingHours> hours, List<TimeOff> timeOff, List<Busy> busy) {
		return new StaffCalendar(id, hours, timeOff, busy);
	}

	static Query query(ZoneId zone, Rules rules, int durationMin, int bufferMin, LocalDate date, Instant now) {
		return new Query(zone, rules, Duration.ofMinutes(durationMin), Duration.ofMinutes(bufferMin), date, now);
	}

	/** "Now" at midnight a week before the date: no notice or horizon effects. */
	static Instant weekBefore(LocalDate date, ZoneId zone) {
		return date.minusDays(7).atStartOfDay(zone).toInstant();
	}

	static Instant at(LocalDate date, String time, ZoneId zone) {
		return date.atTime(LocalTime.parse(time)).atZone(zone).toInstant();
	}

	static List<String> local(List<Instant> starts, ZoneId zone) {
		return starts.stream().map(i -> i.atZone(zone).toLocalTime().toString()).toList();
	}

	static List<Instant> utc(String... instants) {
		return Arrays.stream(instants).map(Instant::parse).toList();
	}

	static Busy busy(LocalDate date, String from, String until, ZoneId zone) {
		return new Busy(at(date, from, zone), at(date, until, zone));
	}

	// ---------------------------------------------------------------- basics

	@Nested
	class WorkingHoursAndGrid {

		@Test
		void slotsFollowTheStepInsideWorkingHours() {
			var calendar = staff(1, List.of(hours(DayOfWeek.MONDAY, "09:00", "11:00")));
			var q = query(ISTANBUL, new Rules(30, 0, 60), 30, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL))
				.containsExactly("09:00", "09:30", "10:00", "10:30");
		}

		@Test
		void theAppointmentMustEndBeforeClosingTime() {
			var calendar = staff(1, List.of(hours(DayOfWeek.MONDAY, "09:00", "11:00")));
			var q = query(ISTANBUL, NO_LIMITS, 60, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL))
				.containsExactly("09:00", "09:15", "09:30", "09:45", "10:00");
		}

		@Test
		void multipleIntervalsPerDayLeaveTheLunchBreakFree() {
			var calendar = staff(1, List.of(hours(DayOfWeek.MONDAY, "09:00", "12:00"),
					hours(DayOfWeek.MONDAY, "13:00", "15:00")));
			var q = query(ISTANBUL, new Rules(30, 0, 60), 60, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			// 11:30 would run into the break, and nothing starts during it
			assertThat(local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL))
				.containsExactly("09:00", "09:30", "10:00", "10:30", "11:00", "13:00", "13:30", "14:00");
		}

		@Test
		void startTimesAreAlignedToTheLocalGridNotToTheShiftStart() {
			var calendar = staff(1, List.of(hours(DayOfWeek.MONDAY, "09:10", "10:30")));
			var q = query(ISTANBUL, new Rules(15, 0, 60), 30, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL))
				.containsExactly("09:15", "09:30", "09:45", "10:00");
		}

		@Test
		void noHoursOnThatWeekdayMeansNoSlots() {
			var calendar = staff(1, List.of(hours(DayOfWeek.TUESDAY, "09:00", "17:00")));
			var q = query(ISTANBUL, NO_LIMITS, 30, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(AvailabilityEngine.startTimes(q, calendar)).isEmpty();
		}

		@Test
		void aServiceLongerThanTheShiftNeverFits() {
			var calendar = staff(1, List.of(hours(DayOfWeek.MONDAY, "09:00", "10:00")));
			var q = query(ISTANBUL, NO_LIMITS, 90, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(AvailabilityEngine.startTimes(q, calendar)).isEmpty();
		}

		@Test
		void midnightAsEndMeansUntilTheEndOfTheDay() {
			var calendar = staff(1, List.of(hours(DayOfWeek.MONDAY, "22:00", "00:00")));
			var q = query(ISTANBUL, new Rules(60, 0, 60), 60, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL)).containsExactly("22:00", "23:00");
		}

		@Test
		void istanbulIsUtcPlusThreeAllYear() {
			var calendar = staff(1, List.of(hours(DayOfWeek.SUNDAY, "09:00", "11:00")));
			// same Sunday on which Berlin changes its clocks: Istanbul does not care
			var q = query(ISTANBUL, new Rules(30, 0, 60), 30, 0, SPRING_FORWARD, weekBefore(SPRING_FORWARD, ISTANBUL));

			assertThat(AvailabilityEngine.startTimes(q, calendar)).containsExactlyElementsOf(utc(
					"2027-03-28T06:00:00Z", "2027-03-28T06:30:00Z", "2027-03-28T07:00:00Z", "2027-03-28T07:30:00Z"));
		}

		@Test
		void invalidInputIsRejected() {
			assertThatThrownBy(() -> hours(DayOfWeek.MONDAY, "12:00", "09:00")).isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> new Rules(0, 0, 1)).isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> query(ISTANBUL, NO_LIMITS, 0, 0, MONDAY, Instant.EPOCH))
				.isInstanceOf(IllegalArgumentException.class);
		}
	}

	// ---------------------------------------------------------------- busy & buffers

	@Nested
	class ExistingAppointmentsAndBuffers {

		final List<WorkingHours> nineToFive = List.of(hours(DayOfWeek.MONDAY, "09:00", "17:00"));

		@Test
		void anExistingAppointmentBlocksOverlappingStarts() {
			var calendar = staff(1, nineToFive, List.of(), List.of(busy(MONDAY, "10:00", "11:00", ISTANBUL)));
			var q = query(ISTANBUL, new Rules(30, 0, 60), 60, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL))
				.startsWith("09:00", "11:00") // 09:00 ends exactly when the other starts: half-open ranges
				.doesNotContain("09:30", "10:00", "10:30");
		}

		@Test
		void theNewAppointmentsBufferMustNotRunIntoTheNextOne() {
			var calendar = staff(1, nineToFive, List.of(), List.of(busy(MONDAY, "10:00", "10:45", ISTANBUL)));
			// 30 min service + 15 min clean-up
			var q = query(ISTANBUL, new Rules(15, 0, 60), 30, 15, MONDAY, weekBefore(MONDAY, ISTANBUL));

			List<String> starts = local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL);
			assertThat(starts).contains("09:15", "10:45").doesNotContain("09:30", "09:45", "10:00", "10:30");
		}

		@Test
		void theExistingAppointmentsBufferIsPartOfItsBusyRange() {
			// existing: 10:00-10:30 plus 15 min buffer, stored as blocked until 10:45
			var calendar = staff(1, nineToFive, List.of(), List.of(busy(MONDAY, "10:00", "10:45", ISTANBUL)));
			var q = query(ISTANBUL, new Rules(15, 0, 60), 30, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL))
				.contains("09:30", "10:45").doesNotContain("10:30");
		}

		@Test
		void theBufferMayRunPastClosingTime() {
			var calendar = staff(1, List.of(hours(DayOfWeek.MONDAY, "09:00", "10:00")));
			var q = query(ISTANBUL, NO_LIMITS, 60, 30, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL)).containsExactly("09:00");
		}

		@Test
		void appointmentsOnOtherDaysDoNotMatter() {
			var calendar = staff(1, nineToFive, List.of(), List.of(busy(MONDAY.minusDays(7), "09:00", "17:00", ISTANBUL)));
			var q = query(ISTANBUL, new Rules(60, 0, 60), 60, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(AvailabilityEngine.startTimes(q, calendar)).hasSize(8);
		}
	}

	// ---------------------------------------------------------------- time off

	@Nested
	class TimeOffRules {

		final List<WorkingHours> week = List.of(hours(DayOfWeek.MONDAY, "09:00", "17:00"),
				hours(DayOfWeek.TUESDAY, "09:00", "17:00"), hours(DayOfWeek.WEDNESDAY, "09:00", "17:00"));

		@Test
		void allDayTimeOffClosesTheDay() {
			var off = new TimeOff(MONDAY.atStartOfDay(), MONDAY.plusDays(1).atStartOfDay());
			var calendar = staff(1, week, List.of(off), List.of());
			var q = query(ISTANBUL, NO_LIMITS, 30, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(AvailabilityEngine.startTimes(q, calendar)).isEmpty();
		}

		@Test
		void partialTimeOffRemovesOnlyOverlappingSlots() {
			var off = new TimeOff(MONDAY.atTime(12, 0), MONDAY.atTime(14, 0));
			var calendar = staff(1, week, List.of(off), List.of());
			var q = query(ISTANBUL, new Rules(60, 0, 60), 60, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL))
				.containsExactly("09:00", "10:00", "11:00", "14:00", "15:00", "16:00");
		}

		@Test
		void multiDayTimeOffSpansTheDaysInBetween() {
			// Monday 15:00 until Wednesday 10:00
			var off = new TimeOff(MONDAY.atTime(15, 0), MONDAY.plusDays(2).atTime(10, 0));
			var calendar = staff(1, week, List.of(off), List.of());
			var rules = new Rules(60, 0, 60);

			assertThat(local(AvailabilityEngine.startTimes(query(ISTANBUL, rules, 60, 0, MONDAY,
					weekBefore(MONDAY, ISTANBUL)), calendar), ISTANBUL)).last().isEqualTo("14:00");
			assertThat(AvailabilityEngine.startTimes(query(ISTANBUL, rules, 60, 0, MONDAY.plusDays(1),
					weekBefore(MONDAY, ISTANBUL)), calendar)).isEmpty();
			assertThat(local(AvailabilityEngine.startTimes(query(ISTANBUL, rules, 60, 0, MONDAY.plusDays(2),
					weekBefore(MONDAY, ISTANBUL)), calendar), ISTANBUL)).first().isEqualTo("10:00");
		}
	}

	// ---------------------------------------------------------------- notice & horizon

	@Nested
	class NoticeAndHorizon {

		final StaffCalendar calendar = staff(1, List.of(hours(DayOfWeek.MONDAY, "09:00", "17:00")));

		@Test
		void minimumNoticeHidesSlotsThatAreTooSoon() {
			Instant now = at(MONDAY, "08:50", ISTANBUL);
			var q = query(ISTANBUL, new Rules(15, 120, 60), 30, 0, MONDAY, now);

			// 08:50 + 2h = 10:50, the next grid time is 11:00
			assertThat(local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL)).first().isEqualTo("11:00");
		}

		@Test
		void aSlotExactlyAtTheNoticeBoundaryIsBookable() {
			Instant now = at(MONDAY, "09:00", ISTANBUL);
			var q = query(ISTANBUL, new Rules(15, 60, 60), 30, 0, MONDAY, now);

			assertThat(local(AvailabilityEngine.startTimes(q, calendar), ISTANBUL)).first().isEqualTo("10:00");
		}

		@Test
		void pastDatesHaveNoSlots() {
			var q = query(ISTANBUL, NO_LIMITS, 30, 0, MONDAY, at(MONDAY.plusDays(1), "08:00", ISTANBUL));

			assertThat(AvailabilityEngine.startTimes(q, calendar)).isEmpty();
		}

		@Test
		void maxDaysAheadIsInclusive() {
			LocalDate today = MONDAY.minusDays(14);
			Instant now = today.atTime(9, 0).atZone(ISTANBUL).toInstant();

			assertThat(AvailabilityEngine.startTimes(query(ISTANBUL, new Rules(15, 0, 14), 30, 0, MONDAY, now), calendar))
				.isNotEmpty();
			assertThat(AvailabilityEngine.startTimes(query(ISTANBUL, new Rules(15, 0, 13), 30, 0, MONDAY, now), calendar))
				.isEmpty();
		}

		@Test
		void todayIsJudgedInTheBusinessTimeZone() {
			// 22:30 UTC on Sunday is already 01:30 on Monday in Istanbul: Monday is "today"
			Instant now = Instant.parse("2027-02-28T22:30:00Z");
			var q = query(ISTANBUL, new Rules(15, 0, 0), 30, 0, MONDAY, now);

			assertThat(AvailabilityEngine.startTimes(q, calendar)).isNotEmpty();
		}
	}

	// ---------------------------------------------------------------- DST

	@Nested
	class DaylightSavingTime {

		@Test
		void springForwardSkipsTheMissingHour() {
			var calendar = staff(1, List.of(hours(DayOfWeek.SUNDAY, "00:00", "06:00")));
			var q = query(BERLIN, new Rules(60, 0, 60), 60, 0, SPRING_FORWARD, weekBefore(SPRING_FORWARD, BERLIN));

			List<Instant> starts = AvailabilityEngine.startTimes(q, calendar);

			// 02:00 local does not exist; the shift is only five real hours long
			assertThat(local(starts, BERLIN)).containsExactly("00:00", "01:00", "03:00", "04:00", "05:00");
			assertThat(starts).containsExactlyElementsOf(utc("2027-03-27T23:00:00Z", "2027-03-28T00:00:00Z",
					"2027-03-28T01:00:00Z", "2027-03-28T02:00:00Z", "2027-03-28T03:00:00Z"));
		}

		@Test
		void springForwardUsesSummerTimeOffsetAfterTheChange() {
			var calendar = staff(1, List.of(hours(DayOfWeek.SUNDAY, "09:00", "12:00")));
			var q = query(BERLIN, new Rules(60, 0, 60), 60, 0, SPRING_FORWARD, weekBefore(SPRING_FORWARD, BERLIN));

			// CEST is UTC+2: 09:00 local is 07:00Z (a fixed +1 offset would say 08:00Z)
			assertThat(AvailabilityEngine.startTimes(q, calendar))
				.containsExactlyElementsOf(utc("2027-03-28T07:00:00Z", "2027-03-28T08:00:00Z", "2027-03-28T09:00:00Z"));
		}

		@Test
		void aShiftStartingInsideTheGapStartsWhenTheClockJumps() {
			var calendar = staff(1, List.of(hours(DayOfWeek.SUNDAY, "02:30", "05:00")));
			var q = query(BERLIN, new Rules(30, 0, 60), 60, 0, SPRING_FORWARD, weekBefore(SPRING_FORWARD, BERLIN));

			assertThat(local(AvailabilityEngine.startTimes(q, calendar), BERLIN)).containsExactly("03:00", "03:30", "04:00");
		}

		@Test
		void anAppointmentMaySpanTheSpringForwardJump() {
			var calendar = staff(1, List.of(hours(DayOfWeek.SUNDAY, "01:00", "04:00")));
			var q = query(BERLIN, new Rules(60, 0, 60), 60, 0, SPRING_FORWARD, weekBefore(SPRING_FORWARD, BERLIN));

			// 01:00 CET + 60 real minutes = 03:00 CEST, still inside the shift
			assertThat(local(AvailabilityEngine.startTimes(q, calendar), BERLIN)).containsExactly("01:00", "03:00");
		}

		@Test
		void fallBackOffersTheRepeatedHourTwice() {
			var calendar = staff(1, List.of(hours(DayOfWeek.SUNDAY, "00:00", "05:00")));
			var q = query(BERLIN, new Rules(60, 0, 60), 60, 0, FALL_BACK, weekBefore(FALL_BACK, BERLIN));

			List<Instant> starts = AvailabilityEngine.startTimes(q, calendar);

			// 00:00 CEST .. 05:00 CET is six real hours; 02:00 exists once in CEST and once in CET
			assertThat(local(starts, BERLIN)).containsExactly("00:00", "01:00", "02:00", "02:00", "03:00", "04:00");
			assertThat(starts).containsExactlyElementsOf(utc("2027-10-30T22:00:00Z", "2027-10-30T23:00:00Z",
					"2027-10-31T00:00:00Z", "2027-10-31T01:00:00Z", "2027-10-31T02:00:00Z", "2027-10-31T03:00:00Z"));
		}

		@Test
		void fallBackUsesWinterTimeOffsetAfterTheChange() {
			var calendar = staff(1, List.of(hours(DayOfWeek.SUNDAY, "09:00", "11:00")));
			var q = query(BERLIN, new Rules(60, 0, 60), 60, 0, FALL_BACK, weekBefore(FALL_BACK, BERLIN));

			assertThat(AvailabilityEngine.startTimes(q, calendar))
				.containsExactlyElementsOf(utc("2027-10-31T08:00:00Z", "2027-10-31T09:00:00Z"));
		}

		@Test
		void busyTimeInTheRepeatedHourBlocksOnlyThatOccurrence() {
			var calendar = staff(1, List.of(hours(DayOfWeek.SUNDAY, "00:00", "05:00")), List.of(),
					List.of(new Busy(Instant.parse("2027-10-31T00:00:00Z"), Instant.parse("2027-10-31T01:00:00Z"))));
			var q = query(BERLIN, new Rules(60, 0, 60), 60, 0, FALL_BACK, weekBefore(FALL_BACK, BERLIN));

			// the first 02:00 (CEST, 00:00Z) is taken, the second 02:00 (CET, 01:00Z) is free
			assertThat(AvailabilityEngine.startTimes(q, calendar))
				.doesNotContain(Instant.parse("2027-10-31T00:00:00Z"))
				.contains(Instant.parse("2027-10-31T01:00:00Z"));
		}

		@Test
		void workingMinutesFollowTheRealLengthOfDstDays() {
			var calendar = staff(1, List.of(hours(DayOfWeek.SUNDAY, "00:00", "06:00")));

			assertThat(AvailabilityEngine.workingMinutes(BERLIN, calendar, SPRING_FORWARD, SPRING_FORWARD)).isEqualTo(5 * 60);
			assertThat(AvailabilityEngine.workingMinutes(BERLIN, calendar, FALL_BACK, FALL_BACK)).isEqualTo(7 * 60);
		}

		@Test
		void minimumNoticeIsRealTimeAcrossTheJump() {
			var calendar = staff(1, List.of(hours(DayOfWeek.SUNDAY, "00:00", "08:00")));
			// now = 01:30 CET; two real hours later it is 04:30 CEST
			Instant now = ZonedDateTime.of(LocalDateTime.of(SPRING_FORWARD, LocalTime.of(1, 30)), BERLIN).toInstant();
			var q = query(BERLIN, new Rules(60, 120, 60), 60, 0, SPRING_FORWARD, now);

			assertThat(local(AvailabilityEngine.startTimes(q, calendar), BERLIN)).first().isEqualTo("05:00");
		}
	}

	// ---------------------------------------------------------------- any staff

	@Nested
	class AnyStaff {

		@Test
		void unionListsWhoIsFreeForEachSlot() {
			var alice = staff(1, List.of(hours(DayOfWeek.MONDAY, "09:00", "10:00")));
			var bob = staff(2, List.of(hours(DayOfWeek.MONDAY, "09:30", "11:00")));
			var q = query(ISTANBUL, new Rules(30, 0, 60), 30, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			List<Slot> slots = AvailabilityEngine.slots(q, List.of(bob, alice));

			assertThat(slots).extracting(s -> s.start().atZone(ISTANBUL).toLocalTime().toString())
				.containsExactly("09:00", "09:30", "10:00", "10:30");
			assertThat(slots).extracting(Slot::staffIds)
				.containsExactly(List.of(1L), List.of(1L, 2L), List.of(2L), List.of(2L));
			assertThat(slots.getFirst().end()).isEqualTo(slots.getFirst().start().plus(Duration.ofMinutes(30)));
		}

		@Test
		void aBusyStaffMemberDropsOutOfTheSlotButOthersRemain() {
			var alice = staff(1, List.of(hours(DayOfWeek.MONDAY, "09:00", "10:00")), List.of(),
					List.of(busy(MONDAY, "09:00", "09:30", ISTANBUL)));
			var bob = staff(2, List.of(hours(DayOfWeek.MONDAY, "09:00", "10:00")));
			var q = query(ISTANBUL, new Rules(30, 0, 60), 30, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(AvailabilityEngine.slots(q, List.of(alice, bob))).extracting(Slot::staffIds)
				.containsExactly(List.of(2L), List.of(1L, 2L));
		}

		@Test
		void noStaffMeansNoSlots() {
			var q = query(ISTANBUL, NO_LIMITS, 30, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(AvailabilityEngine.slots(q, List.of())).isEmpty();
		}

		@Test
		void isBookableAgreesWithTheSlotList() {
			var calendar = staff(1, List.of(hours(DayOfWeek.MONDAY, "09:00", "10:00")));
			var q = query(ISTANBUL, new Rules(30, 0, 60), 30, 0, MONDAY, weekBefore(MONDAY, ISTANBUL));

			assertThat(AvailabilityEngine.isBookable(q, calendar, at(MONDAY, "09:30", ISTANBUL))).isTrue();
			assertThat(AvailabilityEngine.isBookable(q, calendar, at(MONDAY, "09:10", ISTANBUL))).isFalse();
			assertThat(AvailabilityEngine.isBookable(q, calendar, at(MONDAY, "10:00", ISTANBUL))).isFalse();
		}
	}

	// ---------------------------------------------------------------- utilisation

	@Test
	void workingMinutesSubtractTimeOff() {
		var calendar = staff(1, List.of(hours(DayOfWeek.MONDAY, "09:00", "12:00"), hours(DayOfWeek.MONDAY, "13:00", "18:00"),
				hours(DayOfWeek.TUESDAY, "09:00", "17:00")),
				List.of(new TimeOff(MONDAY.atTime(16, 0), MONDAY.plusDays(1).atTime(10, 0))), List.of());

		// Monday 3h + 5h - 2h off, Tuesday 8h - 1h off
		assertThat(AvailabilityEngine.workingMinutes(ISTANBUL, calendar, MONDAY, MONDAY.plusDays(1)))
			.isEqualTo((6 + 7) * 60);
	}
}
