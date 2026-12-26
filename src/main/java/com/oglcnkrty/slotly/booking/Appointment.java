package com.oglcnkrty.slotly.booking;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "appointments")
public class Appointment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "business_id", nullable = false, updatable = false)
	private Long businessId;

	@Column(name = "service_id", nullable = false, updatable = false)
	private Long serviceId;

	@Column(name = "staff_id", nullable = false)
	private Long staffId;

	@Column(name = "starts_at", nullable = false)
	private Instant startsAt;

	@Column(name = "ends_at", nullable = false)
	private Instant endsAt;

	@Column(name = "blocked_until", nullable = false)
	private Instant blockedUntil;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private AppointmentStatus status;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false)
	private AppointmentSource source;

	@Column(name = "customer_name", nullable = false)
	private String customerName;

	@Column(name = "customer_phone")
	private String customerPhone;

	@Column(name = "customer_email")
	private String customerEmail;

	private String note;

	@Column(name = "internal_note")
	private String internalNote;

	@Column(nullable = false, precision = 10, scale = 2, updatable = false)
	private BigDecimal price;

	@Column(nullable = false, updatable = false)
	private String currency;

	@Column(name = "manage_token_hash", nullable = false, unique = true, updatable = false)
	private String manageTokenHash;

	@Column(name = "reminder_24h_sent_at")
	private Instant reminder24hSentAt;

	@Column(name = "reminder_2h_sent_at")
	private Instant reminder2hSentAt;

	@Column(name = "cancelled_at")
	private Instant cancelledAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private long version;

	protected Appointment() {
	}

	Appointment(Long businessId, Long serviceId, AppointmentSource source, BigDecimal price, String currency,
			String manageTokenHash, Instant now) {
		this.businessId = businessId;
		this.serviceId = serviceId;
		this.source = source;
		this.price = price;
		this.currency = currency;
		this.manageTokenHash = manageTokenHash;
		this.status = AppointmentStatus.CONFIRMED;
		this.createdAt = now;
		this.updatedAt = now;
	}

	/**
	 * Moves the appointment. Reminders that are already "due" at booking time are marked as
	 * done right away: a customer booking for this afternoon has just received a
	 * confirmation and does not need a "your appointment is tomorrow" message as well.
	 */
	void schedule(Long staffId, Instant startsAt, Duration duration, Duration bufferAfter, Instant now) {
		this.staffId = staffId;
		this.startsAt = startsAt;
		this.endsAt = startsAt.plus(duration);
		this.blockedUntil = endsAt.plus(bufferAfter);
		Duration lead = Duration.between(now, startsAt);
		this.reminder24hSentAt = lead.compareTo(Duration.ofHours(24)) <= 0 ? now : null;
		this.reminder2hSentAt = lead.compareTo(Duration.ofHours(2)) <= 0 ? now : null;
		this.updatedAt = now;
	}

	void setCustomer(String name, String phone, String email) {
		this.customerName = name;
		this.customerPhone = phone;
		this.customerEmail = email;
	}

	void changeStatus(AppointmentStatus newStatus, Instant now) {
		this.status = newStatus;
		if (newStatus == AppointmentStatus.CANCELLED) {
			this.cancelledAt = now;
		}
		this.updatedAt = now;
	}

	void setNote(String note) {
		this.note = note;
	}

	void setInternalNote(String internalNote, Instant now) {
		this.internalNote = internalNote;
		this.updatedAt = now;
	}

	public Duration duration() {
		return Duration.between(startsAt, endsAt);
	}

	public Long getId() {
		return id;
	}

	public Long getBusinessId() {
		return businessId;
	}

	public Long getServiceId() {
		return serviceId;
	}

	public Long getStaffId() {
		return staffId;
	}

	public Instant getStartsAt() {
		return startsAt;
	}

	public Instant getEndsAt() {
		return endsAt;
	}

	public Instant getBlockedUntil() {
		return blockedUntil;
	}

	public AppointmentStatus getStatus() {
		return status;
	}

	public AppointmentSource getSource() {
		return source;
	}

	public String getCustomerName() {
		return customerName;
	}

	public String getCustomerPhone() {
		return customerPhone;
	}

	public String getCustomerEmail() {
		return customerEmail;
	}

	public String getNote() {
		return note;
	}

	public String getInternalNote() {
		return internalNote;
	}

	public BigDecimal getPrice() {
		return price;
	}

	public String getCurrency() {
		return currency;
	}

	public Instant getCancelledAt() {
		return cancelledAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public long getVersion() {
		return version;
	}
}
