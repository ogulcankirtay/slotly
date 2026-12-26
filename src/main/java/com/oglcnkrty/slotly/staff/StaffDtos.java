package com.oglcnkrty.slotly.staff;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class StaffDtos {

	private StaffDtos() {
	}

	/** {@code serviceIds}, when present, replaces the services this person performs. */
	public record StaffRequest(
			@NotBlank @Size(max = 120) String name,
			@Email @Size(max = 320) String email,
			Boolean active,
			Set<Long> serviceIds) {
	}

	/** Times as "HH:mm" in local business time; an end of "00:00" means midnight. */
	public record WorkingHoursEntry(
			@NotNull DayOfWeek dayOfWeek,
			@NotNull @JsonFormat(pattern = "HH:mm") LocalTime start,
			@NotNull @JsonFormat(pattern = "HH:mm") LocalTime end) {
	}

	public record WorkingHoursRequest(@NotNull @Size(max = 50) List<@Valid @NotNull WorkingHoursEntry> hours) {
	}

	public record StaffResponse(Long id, String name, String email, boolean active, String icalUrl,
			List<Long> serviceIds, List<WorkingHoursEntry> workingHours) {
	}

	/** Missing times mean "from the start of startDate" / "until the end of endDate". */
	public record TimeOffRequest(
			@NotNull LocalDate startDate,
			@NotNull LocalDate endDate,
			@JsonFormat(pattern = "HH:mm") LocalTime startTime,
			@JsonFormat(pattern = "HH:mm") LocalTime endTime,
			@Size(max = 200) String reason) {
	}

	public record TimeOffResponse(Long id, LocalDate startDate, LocalDate endDate,
			@JsonFormat(pattern = "HH:mm") LocalTime startTime, @JsonFormat(pattern = "HH:mm") LocalTime endTime,
			boolean allDay, String reason) {

		static TimeOffResponse of(TimeOff t) {
			return new TimeOffResponse(t.getId(), t.getStartDate(), t.getEndDate(), t.getStartTime(), t.getEndTime(),
					t.isAllDay(), t.getReason());
		}
	}
}
