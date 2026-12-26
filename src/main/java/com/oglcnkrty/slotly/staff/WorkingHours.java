package com.oglcnkrty.slotly.staff;

import java.time.DayOfWeek;
import java.time.LocalTime;

import com.oglcnkrty.slotly.availability.AvailabilityEngine;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * One weekly working interval in local business time.
 */
@Embeddable
public class WorkingHours {

	@Enumerated(EnumType.STRING)
	@Column(name = "day_of_week", nullable = false)
	private DayOfWeek dayOfWeek;

	@Column(name = "start_time", nullable = false)
	private LocalTime startTime;

	@Column(name = "end_time", nullable = false)
	private LocalTime endTime;

	protected WorkingHours() {
	}

	WorkingHours(DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {
		this.dayOfWeek = dayOfWeek;
		this.startTime = startTime;
		this.endTime = endTime;
	}

	public AvailabilityEngine.WorkingHours toEngine() {
		return new AvailabilityEngine.WorkingHours(dayOfWeek, startTime, endTime);
	}

	public DayOfWeek getDayOfWeek() {
		return dayOfWeek;
	}

	public LocalTime getStartTime() {
		return startTime;
	}

	public LocalTime getEndTime() {
		return endTime;
	}
}
