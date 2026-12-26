package com.oglcnkrty.slotly.booking;

import java.time.LocalDate;

import com.oglcnkrty.slotly.availability.AvailabilityService.DaySlots;
import com.oglcnkrty.slotly.booking.BookingDtos.BookingRequest;
import com.oglcnkrty.slotly.booking.BookingDtos.BookingResponse;
import com.oglcnkrty.slotly.booking.BookingDtos.ManageView;
import com.oglcnkrty.slotly.booking.BookingDtos.PublicBusiness;
import com.oglcnkrty.slotly.booking.BookingDtos.RescheduleRequest;
import com.oglcnkrty.slotly.booking.BookingService.BookingResult;
import com.oglcnkrty.slotly.common.BadRequestException;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Unauthenticated endpoints of the booking page and of the customer's manage link.
 */
@RestController
@RequestMapping("/api/public")
@SecurityRequirements
class PublicBookingController {

	private final BookingService booking;

	PublicBookingController(BookingService booking) {
		this.booking = booking;
	}

	@GetMapping("/{slug}")
	PublicBusiness business(@PathVariable String slug) {
		return booking.publicBusiness(slug);
	}

	@GetMapping("/{slug}/availability")
	DaySlots availability(@PathVariable String slug, @RequestParam long serviceId,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
			@RequestParam(required = false) Long staffId) {
		return booking.publicAvailability(slug, serviceId, date, staffId);
	}

	/**
	 * Books an appointment. Send an {@code Idempotency-Key} (e.g. a UUID per booking attempt)
	 * to make retries safe: the same key and body return the original response.
	 */
	@PostMapping("/{slug}/appointments")
	ResponseEntity<BookingResponse> book(@PathVariable String slug, @Valid @RequestBody BookingRequest request,
			@RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
		if (idempotencyKey != null && (idempotencyKey.isBlank() || idempotencyKey.length() > 255)) {
			throw new BadRequestException("Idempotency-Key must be 1-255 characters");
		}
		BookingResult result = booking.book(slug, request, idempotencyKey);
		return ResponseEntity.status(HttpStatus.CREATED)
			.header("Idempotent-Replayed", String.valueOf(result.replayed()))
			.body(result.response());
	}

	@GetMapping("/manage/{token}")
	ManageView manage(@PathVariable String token) {
		return booking.view(token);
	}

	@GetMapping("/manage/{token}/availability")
	DaySlots rescheduleAvailability(@PathVariable String token,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
		return booking.rescheduleAvailability(token, date);
	}

	@PostMapping("/manage/{token}/cancel")
	ManageView cancel(@PathVariable String token) {
		return booking.cancel(token);
	}

	@PostMapping("/manage/{token}/reschedule")
	ManageView reschedule(@PathVariable String token, @Valid @RequestBody RescheduleRequest request) {
		return booking.reschedule(token, request.startsAt());
	}
}
