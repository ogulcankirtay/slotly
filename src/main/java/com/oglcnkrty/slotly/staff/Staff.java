package com.oglcnkrty.slotly.staff;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "staff")
public class Staff {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "business_id", nullable = false, updatable = false)
	private Long businessId;

	@Column(nullable = false)
	private String name;

	private String email;

	@Column(nullable = false)
	private boolean active = true;

	@Column(name = "ical_token", nullable = false, unique = true)
	private String icalToken;

	/** Replaced as a whole on every edit, so a plain element collection is enough. */
	@ElementCollection
	@CollectionTable(name = "staff_working_hours", joinColumns = @JoinColumn(name = "staff_id"))
	private List<WorkingHours> workingHours = new ArrayList<>();

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Staff() {
	}

	Staff(Long businessId, String icalToken, Instant createdAt) {
		this.businessId = businessId;
		this.icalToken = icalToken;
		this.createdAt = createdAt;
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

	public String getEmail() {
		return email;
	}

	void setEmail(String email) {
		this.email = email;
	}

	public boolean isActive() {
		return active;
	}

	void setActive(boolean active) {
		this.active = active;
	}

	public String getIcalToken() {
		return icalToken;
	}

	void setIcalToken(String icalToken) {
		this.icalToken = icalToken;
	}

	public List<WorkingHours> getWorkingHours() {
		return workingHours;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
