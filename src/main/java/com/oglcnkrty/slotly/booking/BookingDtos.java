package com.oglcnkrty.slotly.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class BookingDtos {

	private BookingDtos() {
	}

	/** At least one of phone and e-mail is required, so the business can reach the customer. */
	public record CustomerInfo(
			@NotBlank @Size(max = 120) String name,
			@Size(max = 40) @Pattern(regexp = "\\+?[0-9 ()-]{6,40}", message = "must be a phone number") String phone,
			@Email @Size(max = 320) String email) {
	}

	/** {@code staffId} null means "anyone": the least busy free staff member is picked. */
	public record BookingRequest(
			@NotNull Long serviceId,
			Long staffId,
			@NotNull Instant startsAt,
			@NotNull @Valid CustomerInfo customer,
			@Size(max = 1000) String note) {
	}

	public record Ref(Long id, String name) {
	}

	public record BookingResponse(Long id, AppointmentStatus status, Instant startsAt, Instant endsAt, String timezone,
			Ref service, Ref staff, String customerName, BigDecimal price, String currency, String manageToken,
			String manageUrl) {
	}

	public record RescheduleRequest(@NotNull Instant startsAt) {
	}

	public record BusinessSummary(String name, String slug, String phone, String address) {
	}

	/** What the customer sees behind their manage link. */
	public record ManageView(Long id, AppointmentStatus status, Instant startsAt, Instant endsAt, String timezone,
			BusinessSummary business, Ref service, Ref staff, String customerName, String note, BigDecimal price,
			String currency, boolean canChange, Instant changeDeadline) {
	}

	// public business page ------------------------------------------------------

	public record PublicRules(int slotStepMinutes, int minNoticeMinutes, int maxDaysAhead, int cancellationCutoffHours) {
	}

	public record PublicService(Long id, String name, String description, int durationMinutes, BigDecimal price,
			String currency, List<Long> staffIds) {
	}

	public record PublicBusiness(String name, String slug, String timezone, String phone, String address,
			PublicRules rules, List<PublicService> services, List<Ref> staff) {
	}

	// admin -------------------------------------------------------------------------

	public record AdminBookingRequest(
			@NotNull Long serviceId,
			@NotNull Long staffId,
			@NotNull Instant startsAt,
			@NotNull @Valid CustomerInfo customer,
			@Size(max = 1000) String note,
			@Size(max = 2000) String internalNote) {
	}

	public record StatusRequest(@NotNull AppointmentStatus status) {
	}

	public record InternalNoteRequest(@Size(max = 2000) String internalNote) {
	}

	public record AppointmentResponse(Long id, AppointmentStatus status, AppointmentSource source, Instant startsAt,
			Instant endsAt, Instant blockedUntil, Ref service, Ref staff, CustomerInfo customer, String note,
			String internalNote, BigDecimal price, String currency, Instant createdAt, Instant cancelledAt) {
	}
}
