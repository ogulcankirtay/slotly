package com.oglcnkrty.slotly.catalog;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/**
 * Something a customer can book: "Haircut, 45 min, 450 TRY". Named ServiceOffering to keep
 * clear of Spring's {@code @Service}; the table and the API call it a service.
 */
@Entity
@Table(name = "services")
public class ServiceOffering {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "business_id", nullable = false, updatable = false)
	private Long businessId;

	@Column(nullable = false)
	private String name;

	private String description;

	@Column(name = "duration_minutes", nullable = false)
	private int durationMinutes;

	@Column(name = "buffer_after_minutes", nullable = false)
	private int bufferAfterMinutes;

	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal price;

	@Column(nullable = false)
	private String currency;

	@Column(nullable = false)
	private boolean active = true;

	/** Staff members who can perform this service. */
	@ElementCollection
	@CollectionTable(name = "service_staff", joinColumns = @JoinColumn(name = "service_id"))
	@Column(name = "staff_id")
	private Set<Long> staffIds = new HashSet<>();

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected ServiceOffering() {
	}

	ServiceOffering(Long businessId, Instant createdAt) {
		this.businessId = businessId;
		this.createdAt = createdAt;
	}

	public Duration duration() {
		return Duration.ofMinutes(durationMinutes);
	}

	public Duration bufferAfter() {
		return Duration.ofMinutes(bufferAfterMinutes);
	}

	public Long getId() {
		return id;
	}

	public Long getBusinessId() {
		return businessId;
	}

	public String getName() {
		return name;
	}

	void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	void setDescription(String description) {
		this.description = description;
	}

	public int getDurationMinutes() {
		return durationMinutes;
	}

	void setDurationMinutes(int durationMinutes) {
		this.durationMinutes = durationMinutes;
	}

	public int getBufferAfterMinutes() {
		return bufferAfterMinutes;
	}

	void setBufferAfterMinutes(int bufferAfterMinutes) {
		this.bufferAfterMinutes = bufferAfterMinutes;
	}

	public BigDecimal getPrice() {
		return price;
	}

	void setPrice(BigDecimal price) {
		this.price = price;
	}

	public String getCurrency() {
		return currency;
	}

	void setCurrency(String currency) {
		this.currency = currency;
	}

	public boolean isActive() {
		return active;
	}

	void setActive(boolean active) {
		this.active = active;
	}

	public Set<Long> getStaffIds() {
		return staffIds;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
