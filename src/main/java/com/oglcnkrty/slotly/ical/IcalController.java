package com.oglcnkrty.slotly.ical;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.oglcnkrty.slotly.booking.Appointment;
import com.oglcnkrty.slotly.booking.AppointmentRepository;
import com.oglcnkrty.slotly.business.Business;
import com.oglcnkrty.slotly.business.BusinessRepository;
import com.oglcnkrty.slotly.catalog.ServiceOffering;
import com.oglcnkrty.slotly.catalog.ServiceOfferingRepository;
import com.oglcnkrty.slotly.common.NotFoundException;
import com.oglcnkrty.slotly.staff.Staff;
import com.oglcnkrty.slotly.staff.StaffRepository;

import org.springframework.data.domain.Limit;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Private calendar feed per staff member, for subscribing from Google Calendar, Apple
 * Calendar or Outlook. The token in the URL is the only credential (calendar apps cannot
 * send a bearer token); it can be rotated if the link leaks.
 */
@RestController
class IcalController {

	static final MediaType TEXT_CALENDAR = new MediaType("text", "calendar", StandardCharsets.UTF_8);

	private final StaffRepository staff;
	private final BusinessRepository businesses;
	private final ServiceOfferingRepository services;
	private final AppointmentRepository appointments;
	private final Clock clock;

	IcalController(StaffRepository staff, BusinessRepository businesses, ServiceOfferingRepository services,
			AppointmentRepository appointments, Clock clock) {
		this.staff = staff;
		this.businesses = businesses;
		this.services = services;
		this.appointments = appointments;
		this.clock = clock;
	}

	@GetMapping("/ical/{token}.ics")
	@Transactional(readOnly = true)
	ResponseEntity<String> feed(@PathVariable String token) {
		Staff member = staff.findByIcalToken(token).orElseThrow(() -> new NotFoundException("Calendar"));
		Business business = businesses.findById(member.getBusinessId()).orElseThrow();
		Instant now = clock.instant();
		// a day of history keeps today's finished appointments visible
		List<Appointment> upcoming = appointments.findUpcomingForStaff(member.getId(), now.minus(Duration.ofDays(1)),
				Limit.of(500));
		Map<Long, String> serviceNames = services.findByBusinessIdOrderByNameAsc(business.getId()).stream()
			.collect(Collectors.toMap(ServiceOffering::getId, ServiceOffering::getName));
		List<IcalWriter.Event> events = upcoming.stream()
			.map(a -> new IcalWriter.Event("appointment-" + a.getId() + "@slotly", a.getStartsAt(), a.getEndsAt(),
					serviceNames.getOrDefault(a.getServiceId(), "Appointment") + " - " + a.getCustomerName(),
					description(a), business.getAddress(), a.getVersion()))
			.toList();
		String body = IcalWriter.calendar(business.getName() + " - " + member.getName(), events, now);
		return ResponseEntity.ok()
			.contentType(TEXT_CALENDAR)
			.cacheControl(CacheControl.noStore())
			.body(body);
	}

	private static String description(Appointment a) {
		StringBuilder text = new StringBuilder("Customer: ").append(a.getCustomerName());
		if (a.getCustomerPhone() != null) {
			text.append("\nPhone: ").append(a.getCustomerPhone());
		}
		if (a.getNote() != null) {
			text.append("\nNote: ").append(a.getNote());
		}
		return text.toString();
	}
}
