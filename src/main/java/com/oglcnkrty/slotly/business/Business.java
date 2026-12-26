package com.oglcnkrty.slotly.business;

import java.time.Instant;
import java.time.ZoneId;

import com.oglcnkrty.slotly.availability.AvailabilityEngine;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A tenant: a salon, practice or clinic with its own public booking page.
 */
@Entity
@Table(name = "businesses")
public class Business {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "owner_id", nullable = false, updatable = false)
	private Long ownerId;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false, unique = true)
	private String slug;

	@Column(nullable = false)
	private String timezone;

	private String phone;

	private String address;

	@Column(name = "slot_step_minutes", nullable = false)
	private int slotStepMinutes;

	@Column(name = "min_notice_minutes", nullable = false)
	private int minNoticeMinutes;

	@Column(name = "max_days_ahead", nullable = false)
	private int maxDaysAhead;

	@Column(name = "cancellation_cutoff_hours", nullable = false)
	private int cancellationCutoffHours;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Business() {
	}

	Business(Long ownerId, Instant createdAt) {
		this.ownerId = ownerId;
		this.createdAt = createdAt;
	}

	public ZoneId zone() {
		return ZoneId.of(timezone);
	}

	/** Rules for customers booking online. */
	public AvailabilityEngine.Rules publicRules() {
		return new AvailabilityEngine.Rules(slotStepMinutes, minNoticeMinutes, maxDaysAhead);
	}

	/**
	 * Rules for staff entering a booking themselves: no minimum notice (walk-ins) and no
	 * booking horizon, but working hours, time off and the slot grid still apply.
	 */
	public AvailabilityEngine.Rules adminRules() {
		return new AvailabilityEngine.Rules(slotStepMinutes, 0, 3650);
	}

	public Long getId() {
		return id;
	}

	public Long getOwnerId() {
		return ownerId;
	}

	public String getName() {
		return name;
	}

	void setName(String name) {
		this.name = name;
	}

	public String getSlug() {
		return slug;
	}

	void setSlug(String slug) {
		this.slug = slug;
	}

	public String getTimezone() {
		return timezone;
	}

	void setTimezone(String timezone) {
		this.timezone = timezone;
	}

	public String getPhone() {
		return phone;
	}

	void setPhone(String phone) {
		this.phone = phone;
	}

	public String getAddress() {
		return address;
	}

	void setAddress(String address) {
		this.address = address;
	}

	public int getSlotStepMinutes() {
		return slotStepMinutes;
	}

	void setSlotStepMinutes(int slotStepMinutes) {
		this.slotStepMinutes = slotStepMinutes;
	}

	public int getMinNoticeMinutes() {
		return minNoticeMinutes;
	}

	void setMinNoticeMinutes(int minNoticeMinutes) {
		this.minNoticeMinutes = minNoticeMinutes;
	}

	public int getMaxDaysAhead() {
		return maxDaysAhead;
	}

	void setMaxDaysAhead(int maxDaysAhead) {
		this.maxDaysAhead = maxDaysAhead;
	}

	public int getCancellationCutoffHours() {
		return cancellationCutoffHours;
	}

	void setCancellationCutoffHours(int cancellationCutoffHours) {
		this.cancellationCutoffHours = cancellationCutoffHours;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
