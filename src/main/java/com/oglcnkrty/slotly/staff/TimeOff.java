package com.oglcnkrty.slotly.staff;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

import com.oglcnkrty.slotly.availability.AvailabilityEngine;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A continuous local period away from work: from {@code startDate startTime} (start of day
 * if no time) to {@code endDate endTime} (end of day if no time). "All day" is simply both
 * times absent; "Friday afternoon" is one date with a start time only.
 */
@Entity
@Table(name = "staff_time_off")
public class TimeOff {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "staff_id", nullable = false, updatable = false)
	private Long staffId;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	@Column(name = "end_date", nullable = false)
	private LocalDate endDate;

	@Column(name = "start_time")
	private LocalTime startTime;

	@Column(name = "end_time")
	private LocalTime endTime;

	private String reason;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected TimeOff() {
	}

	TimeOff(Long staffId, LocalDate startDate, LocalDate endDate, LocalTime startTime, LocalTime endTime, String reason,
			Instant createdAt) {
		this.staffId = staffId;
		this.startDate = startDate;
		this.endDate = endDate;
		this.startTime = startTime;
		this.endTime = endTime;
		this.reason = reason;
		this.createdAt = createdAt;
	}

	public boolean isAllDay() {
		return startTime == null && endTime == null;
	}

	public AvailabilityEngine.TimeOff toEngine() {
		return new AvailabilityEngine.TimeOff(startDate.atTime(startTime == null ? LocalTime.MIDNIGHT : startTime),
				endTime == null ? endDate.plusDays(1).atStartOfDay() : endDate.atTime(endTime));
	}

	public Long getId() {
		return id;
	}

	public Long getStaffId() {
		return staffId;
	}

	public LocalDate getStartDate() {
		return startDate;
	}

	public LocalDate getEndDate() {
		return endDate;
	}

	public LocalTime getStartTime() {
		return startTime;
	}

	public LocalTime getEndTime() {
		return endTime;
	}

	public String getReason() {
		return reason;
	}
}
