package com.oglcnkrty.slotly.booking;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.oglcnkrty.slotly.availability.AvailabilityEngine.Query;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.StaffCalendar;
import com.oglcnkrty.slotly.availability.AvailabilityService;
import com.oglcnkrty.slotly.availability.AvailabilityService.DaySlots;
import com.oglcnkrty.slotly.booking.BookingDtos.AdminBookingRequest;
import com.oglcnkrty.slotly.booking.BookingDtos.AppointmentResponse;
import com.oglcnkrty.slotly.booking.BookingDtos.CustomerInfo;
import com.oglcnkrty.slotly.booking.BookingDtos.Ref;
import com.oglcnkrty.slotly.business.Business;
import com.oglcnkrty.slotly.business.BusinessAccess;
import com.oglcnkrty.slotly.catalog.ServiceOffering;
import com.oglcnkrty.slotly.catalog.ServiceOfferingRepository;
import com.oglcnkrty.slotly.common.BadRequestException;
import com.oglcnkrty.slotly.common.ConflictException;
import com.oglcnkrty.slotly.common.NotFoundException;
import com.oglcnkrty.slotly.common.Tokens;
import com.oglcnkrty.slotly.notify.NotificationOutbox;
import com.oglcnkrty.slotly.staff.Staff;
import com.oglcnkrty.slotly.staff.StaffRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The business's side of appointments: calendar listing, manual bookings, status changes.
 */
@Service
class AdminAppointmentService {

	/** Allowed status changes. Everything ends from CONFIRMED; final states stay final. */
	private static final Set<AppointmentStatus> FROM_CONFIRMED = Set.of(AppointmentStatus.COMPLETED,
			AppointmentStatus.NO_SHOW, AppointmentStatus.CANCELLED);

	private static final int MAX_RANGE_DAYS = 93;

	private final BusinessAccess access;
	private final ServiceOfferingRepository services;
	private final StaffRepository staff;
	private final AppointmentRepository appointments;
	private final AvailabilityService availability;
	private final BookingSupport support;
	private final NotificationOutbox outbox;
	private final BookingMetrics metrics;
	private final Clock clock;

	AdminAppointmentService(BusinessAccess access, ServiceOfferingRepository services, StaffRepository staff,
			AppointmentRepository appointments, AvailabilityService availability, BookingSupport support,
			NotificationOutbox outbox, BookingMetrics metrics, Clock clock) {
		this.access = access;
		this.services = services;
		this.staff = staff;
		this.appointments = appointments;
		this.availability = availability;
		this.support = support;
		this.outbox = outbox;
		this.metrics = metrics;
		this.clock = clock;
	}

	/** Appointments starting on the local dates {@code from..to} (inclusive). */
	@Transactional(readOnly = true)
	List<AppointmentResponse> list(long userId, long businessId, LocalDate from, LocalDate to, Long staffId) {
		Business business = access.owned(userId, businessId);
		if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
			throw new BadRequestException("Date range must be ascending and at most " + MAX_RANGE_DAYS + " days");
		}
		ZoneId zone = business.zone();
		List<Appointment> found = appointments.findForBusiness(business.getId(), from.atStartOfDay(zone).toInstant(),
				to.plusDays(1).atStartOfDay(zone).toInstant(), staffId);
		Names names = names(business);
		return found.stream().map(a -> toResponse(a, names)).toList();
	}

	@Transactional(readOnly = true)
	AppointmentResponse get(long userId, long businessId, long appointmentId) {
		Business business = access.owned(userId, businessId);
		return toResponse(find(business, appointmentId), names(business));
	}

	@Transactional(readOnly = true)
	DaySlots availability(long userId, long businessId, long serviceId, LocalDate date, Long staffId) {
		Business business = access.owned(userId, businessId);
		return availability.slots(business, service(business, serviceId), date, staffId, business.adminRules());
	}

	/**
	 * Phone bookings and walk-ins. Minimum notice and the booking horizon do not apply, but
	 * working hours, time off and, above all, the overlap constraint still do.
	 */
	@Transactional
	AppointmentResponse create(long userId, long businessId, AdminBookingRequest request) {
		Business business = access.owned(userId, businessId);
		ServiceOffering service = service(business, request.serviceId());
		CustomerInfo customer = normalizeAdmin(request.customer());
		LocalDate date = BookingSupport.localDate(request.startsAt(), business.zone());
		Query query = availability.query(business, service, date, business.adminRules());
		List<StaffCalendar> calendars = availability.calendars(business, service, date, request.staffId(), null);
		long staffId = support.chooseStaff(query, calendars, request.startsAt(), business.zone());

		Instant now = clock.instant();
		String token = Tokens.random();
		Appointment appointment = new Appointment(business.getId(), service.getId(), AppointmentSource.ADMIN,
				service.getPrice(), service.getCurrency(), Tokens.sha256(token), now);
		appointment.schedule(staffId, request.startsAt(), service.duration(), service.bufferAfter(), now);
		appointment.setCustomer(customer.name(), customer.phone(), customer.email());
		appointment.setNote(BookingSupport.blankToNull(request.note()));
		appointment.setInternalNote(BookingSupport.blankToNull(request.internalNote()), now);
		support.saveGuarded(appointment);
		// the customer still gets a confirmation (and their own manage link); the owner made it
		outbox.bookingConfirmed(appointment.getId(), support.manageUrl(token), false);
		metrics.created(AppointmentSource.ADMIN);
		return toResponse(appointment, names(business));
	}

	@Transactional
	AppointmentResponse updateStatus(long userId, long businessId, long appointmentId, AppointmentStatus status) {
		Business business = access.owned(userId, businessId);
		Appointment appointment = find(business, appointmentId);
		if (appointment.getStatus() != AppointmentStatus.CONFIRMED || !FROM_CONFIRMED.contains(status)) {
			throw new ConflictException("Cannot change status from " + appointment.getStatus() + " to " + status);
		}
		appointment.changeStatus(status, clock.instant());
		appointments.flush();
		if (status == AppointmentStatus.CANCELLED) {
			outbox.bookingCancelled(appointment.getId(), false);
			metrics.cancelled("BUSINESS");
		}
		return toResponse(appointment, names(business));
	}

	@Transactional
	AppointmentResponse updateInternalNote(long userId, long businessId, long appointmentId, String note) {
		Business business = access.owned(userId, businessId);
		Appointment appointment = find(business, appointmentId);
		appointment.setInternalNote(BookingSupport.blankToNull(note), clock.instant());
		appointments.flush();
		return toResponse(appointment, names(business));
	}

	private Appointment find(Business business, long appointmentId) {
		return appointments.findByIdAndBusinessId(appointmentId, business.getId())
			.orElseThrow(() -> new NotFoundException("Appointment"));
	}

	private ServiceOffering service(Business business, long serviceId) {
		return services.findByIdAndBusinessId(serviceId, business.getId())
			.orElseThrow(() -> new NotFoundException("Service"));
	}

	/** A walk-in may come without contact details; the name is enough. */
	private static CustomerInfo normalizeAdmin(CustomerInfo c) {
		String email = BookingSupport.blankToNull(c.email());
		return new CustomerInfo(c.name().trim(), BookingSupport.blankToNull(c.phone()),
				email == null ? null : email.toLowerCase());
	}

	private record Names(Map<Long, String> services, Map<Long, String> staff) {
	}

	private Names names(Business business) {
		return new Names(
				services.findByBusinessIdOrderByNameAsc(business.getId()).stream()
					.collect(Collectors.toMap(ServiceOffering::getId, ServiceOffering::getName)),
				staff.findByBusinessIdOrderByNameAsc(business.getId()).stream()
					.collect(Collectors.toMap(Staff::getId, Staff::getName, (a, b) -> a)));
	}

	private static AppointmentResponse toResponse(Appointment a, Names names) {
		return new AppointmentResponse(a.getId(), a.getStatus(), a.getSource(), a.getStartsAt(), a.getEndsAt(),
				a.getBlockedUntil(), new Ref(a.getServiceId(), names.services().get(a.getServiceId())),
				new Ref(a.getStaffId(), names.staff().get(a.getStaffId())),
				new CustomerInfo(a.getCustomerName(), a.getCustomerPhone(), a.getCustomerEmail()), a.getNote(),
				a.getInternalNote(), a.getPrice(), a.getCurrency(), a.getCreatedAt(), a.getCancelledAt());
	}
}
