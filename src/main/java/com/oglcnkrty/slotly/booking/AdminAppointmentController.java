package com.oglcnkrty.slotly.booking;

import java.time.LocalDate;
import java.util.List;

import com.oglcnkrty.slotly.availability.AvailabilityService.DaySlots;
import com.oglcnkrty.slotly.booking.BookingDtos.AdminBookingRequest;
import com.oglcnkrty.slotly.booking.BookingDtos.AppointmentResponse;
import com.oglcnkrty.slotly.booking.BookingDtos.InternalNoteRequest;
import com.oglcnkrty.slotly.booking.BookingDtos.StatusRequest;
import com.oglcnkrty.slotly.common.CurrentUser;
import jakarta.validation.Valid;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/businesses/{businessId}")
class AdminAppointmentController {

	private final AdminAppointmentService service;

	AdminAppointmentController(AdminAppointmentService service) {
		this.service = service;
	}

	@GetMapping("/appointments")
	List<AppointmentResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) Long staffId) {
		return service.list(CurrentUser.id(jwt), businessId, from, to, staffId);
	}

	@PostMapping("/appointments")
	@ResponseStatus(HttpStatus.CREATED)
	AppointmentResponse create(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@Valid @RequestBody AdminBookingRequest request) {
		return service.create(CurrentUser.id(jwt), businessId, request);
	}

	@GetMapping("/appointments/{appointmentId}")
	AppointmentResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@PathVariable long appointmentId) {
		return service.get(CurrentUser.id(jwt), businessId, appointmentId);
	}

	@PatchMapping("/appointments/{appointmentId}/status")
	AppointmentResponse status(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@PathVariable long appointmentId, @Valid @RequestBody StatusRequest request) {
		return service.updateStatus(CurrentUser.id(jwt), businessId, appointmentId, request.status());
	}

	@PutMapping("/appointments/{appointmentId}/internal-note")
	AppointmentResponse internalNote(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@PathVariable long appointmentId, @Valid @RequestBody InternalNoteRequest request) {
		return service.updateInternalNote(CurrentUser.id(jwt), businessId, appointmentId, request.internalNote());
	}

	/** Like the public availability, but without minimum notice: for phone bookings and walk-ins. */
	@GetMapping("/availability")
	DaySlots availability(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@RequestParam long serviceId, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
			@RequestParam(required = false) Long staffId) {
		return service.availability(CurrentUser.id(jwt), businessId, serviceId, date, staffId);
	}
}
