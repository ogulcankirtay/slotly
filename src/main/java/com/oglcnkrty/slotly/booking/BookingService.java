package com.oglcnkrty.slotly.booking;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.oglcnkrty.slotly.availability.AvailabilityEngine.Query;
import com.oglcnkrty.slotly.availability.AvailabilityEngine.StaffCalendar;
import com.oglcnkrty.slotly.availability.AvailabilityService;
import com.oglcnkrty.slotly.availability.AvailabilityService.DaySlots;
import com.oglcnkrty.slotly.booking.BookingDtos.BookingRequest;
import com.oglcnkrty.slotly.booking.BookingDtos.BookingResponse;
import com.oglcnkrty.slotly.booking.BookingDtos.BusinessSummary;
import com.oglcnkrty.slotly.booking.BookingDtos.CustomerInfo;
import com.oglcnkrty.slotly.booking.BookingDtos.ManageView;
import com.oglcnkrty.slotly.booking.BookingDtos.PublicBusiness;
import com.oglcnkrty.slotly.booking.BookingDtos.PublicRules;
import com.oglcnkrty.slotly.booking.BookingDtos.PublicService;
import com.oglcnkrty.slotly.booking.BookingDtos.Ref;
import com.oglcnkrty.slotly.business.Business;
import com.oglcnkrty.slotly.business.BusinessAccess;
import com.oglcnkrty.slotly.business.BusinessRepository;
import com.oglcnkrty.slotly.catalog.ServiceOffering;
import com.oglcnkrty.slotly.catalog.ServiceOfferingRepository;
import com.oglcnkrty.slotly.common.ConflictException;
import com.oglcnkrty.slotly.common.NotFoundException;
import com.oglcnkrty.slotly.common.Tokens;
import com.oglcnkrty.slotly.notify.NotificationOutbox;
import com.oglcnkrty.slotly.staff.Staff;
import com.oglcnkrty.slotly.staff.StaffRepository;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The customer-facing side: the public booking page and the self-service manage link.
 */
@Service
public class BookingService {

	private final BusinessAccess access;
	private final BusinessRepository businesses;
	private final ServiceOfferingRepository services;
	private final StaffRepository staff;
	private final AppointmentRepository appointments;
	private final AvailabilityService availability;
	private final BookingSupport support;
	private final IdempotencyStore idempotency;
	private final NotificationOutbox outbox;
	private final BookingMetrics metrics;
	private final JsonMapper json;
	private final Clock clock;

	BookingService(BusinessAccess access, BusinessRepository businesses, ServiceOfferingRepository services,
			StaffRepository staff, AppointmentRepository appointments, AvailabilityService availability,
			BookingSupport support, IdempotencyStore idempotency, NotificationOutbox outbox, BookingMetrics metrics,
			JsonMapper json, Clock clock) {
		this.access = access;
		this.businesses = businesses;
		this.services = services;
		this.staff = staff;
		this.appointments = appointments;
		this.availability = availability;
		this.support = support;
		this.idempotency = idempotency;
		this.outbox = outbox;
		this.metrics = metrics;
		this.json = json;
		this.clock = clock;
	}

	/** {@code replayed} tells the controller the response came from the idempotency store. */
	public record BookingResult(BookingResponse response, boolean replayed) {
	}

	@Transactional(readOnly = true)
	public PublicBusiness publicBusiness(String slug) {
		Business business = access.bySlug(slug);
		List<Staff> activeStaff = staff.findByBusinessIdOrderByNameAsc(business.getId()).stream()
			.filter(Staff::isActive)
			.toList();
		Set<Long> activeIds = activeStaff.stream().map(Staff::getId).collect(Collectors.toSet());
		List<PublicService> offered = services.findByBusinessIdAndActiveTrueOrderByNameAsc(business.getId()).stream()
			.map(s -> new PublicService(s.getId(), s.getName(), s.getDescription(), s.getDurationMinutes(), s.getPrice(),
					s.getCurrency(), s.getStaffIds().stream().filter(activeIds::contains).sorted().toList()))
			.toList();
		return new PublicBusiness(business.getName(), business.getSlug(), business.getTimezone(), business.getPhone(),
				business.getAddress(),
				new PublicRules(business.getSlotStepMinutes(), business.getMinNoticeMinutes(), business.getMaxDaysAhead(),
						business.getCancellationCutoffHours()),
				offered, activeStaff.stream().map(s -> new Ref(s.getId(), s.getName())).toList());
	}

	@Transactional(readOnly = true)
	public DaySlots publicAvailability(String slug, long serviceId, LocalDate date, Long staffId) {
		Business business = access.bySlug(slug);
		return availability.slots(business, activeService(business, serviceId), date, staffId, business.publicRules());
	}

	@Transactional
	public BookingResult book(String slug, BookingRequest request, String idempotencyKey) {
		Business business = access.bySlug(slug);
		String scope = "booking:" + business.getId();
		if (idempotencyKey != null) {
			Optional<String> previous = idempotency.begin(scope, idempotencyKey,
					Tokens.sha256(json.writeValueAsString(request)));
			if (previous.isPresent()) {
				return new BookingResult(json.readValue(previous.get(), BookingResponse.class), true);
			}
		}
		ServiceOffering service = activeService(business, request.serviceId());
		CustomerInfo customer = BookingSupport.normalize(request.customer());
		LocalDate date = BookingSupport.localDate(request.startsAt(), business.zone());
		Query query = availability.query(business, service, date, business.publicRules());
		List<StaffCalendar> calendars = availability.calendars(business, service, date, request.staffId(), null);
		long staffId = support.chooseStaff(query, calendars, request.startsAt(), business.zone());

		Instant now = clock.instant();
		String token = Tokens.random();
		Appointment appointment = new Appointment(business.getId(), service.getId(), AppointmentSource.ONLINE,
				service.getPrice(), service.getCurrency(), Tokens.sha256(token), now);
		appointment.schedule(staffId, request.startsAt(), service.duration(), service.bufferAfter(), now);
		appointment.setCustomer(customer.name(), customer.phone(), customer.email());
		appointment.setNote(BookingSupport.blankToNull(request.note()));
		support.saveGuarded(appointment);

		String manageUrl = support.manageUrl(token);
		outbox.bookingConfirmed(appointment.getId(), manageUrl, true);
		metrics.created(AppointmentSource.ONLINE);

		String staffName = staff.findById(staffId).map(Staff::getName).orElse(null);
		BookingResponse response = new BookingResponse(appointment.getId(), appointment.getStatus(),
				appointment.getStartsAt(), appointment.getEndsAt(), business.getTimezone(),
				new Ref(service.getId(), service.getName()), new Ref(staffId, staffName), customer.name(),
				appointment.getPrice(), appointment.getCurrency(), token, manageUrl);
		if (idempotencyKey != null) {
			idempotency.complete(scope, idempotencyKey, HttpStatus.CREATED.value(), json.writeValueAsString(response));
		}
		return new BookingResult(response, false);
	}

	@Transactional(readOnly = true)
	public ManageView view(String token) {
		Appointment appointment = byToken(token);
		return toView(appointment, business(appointment));
	}

	@Transactional
	public ManageView cancel(String token) {
		Appointment appointment = byToken(token);
		Business business = business(appointment);
		requireChangeable(appointment, business);
		appointment.changeStatus(AppointmentStatus.CANCELLED, clock.instant());
		appointments.flush();
		outbox.bookingCancelled(appointment.getId(), true);
		metrics.cancelled("CUSTOMER");
		return toView(appointment, business);
	}

	/**
	 * Free times for moving an appointment: same service and staff member, and the
	 * appointment itself does not count as busy, so slots overlapping it are offered too.
	 */
	@Transactional(readOnly = true)
	public DaySlots rescheduleAvailability(String token, LocalDate date) {
		Appointment appointment = byToken(token);
		Business business = business(appointment);
		requireChangeable(appointment, business);
		ServiceOffering service = services.findById(appointment.getServiceId()).orElseThrow();
		return availability.slots(business, service, date, appointment.getStaffId(), business.publicRules(),
				appointment.getId());
	}

	/**
	 * Same staff member, new time. The new slot passes the same engine checks as a fresh
	 * booking (the appointment itself is ignored as "busy"), and the exclusion constraint
	 * protects the update exactly as it protects inserts.
	 */
	@Transactional
	public ManageView reschedule(String token, Instant startsAt) {
		Appointment appointment = byToken(token);
		Business business = business(appointment);
		requireChangeable(appointment, business);
		ServiceOffering service = services.findById(appointment.getServiceId()).orElseThrow();
		LocalDate date = BookingSupport.localDate(startsAt, business.zone());
		Query query = availability.query(business, service, date, business.publicRules());
		List<StaffCalendar> calendars = availability.calendars(business, service, date, appointment.getStaffId(),
				appointment.getId());
		support.chooseStaff(query, calendars, startsAt, business.zone());

		Instant previous = appointment.getStartsAt();
		appointment.schedule(appointment.getStaffId(), startsAt, service.duration(), service.bufferAfter(),
				clock.instant());
		support.saveGuarded(appointment);
		outbox.bookingRescheduled(appointment.getId(), previous, support.manageUrl(token));
		metrics.rescheduled();
		return toView(appointment, business);
	}

	private void requireChangeable(Appointment appointment, Business business) {
		if (appointment.getStatus() != AppointmentStatus.CONFIRMED) {
			throw new ConflictException("This appointment is " + appointment.getStatus().name().toLowerCase().replace('_', ' '));
		}
		if (clock.instant().isAfter(changeDeadline(appointment, business))) {
			throw new ConflictException("Appointments can only be changed up to " + business.getCancellationCutoffHours()
					+ " hours in advance; please call the business");
		}
	}

	private static Instant changeDeadline(Appointment appointment, Business business) {
		return appointment.getStartsAt().minus(Duration.ofHours(business.getCancellationCutoffHours()));
	}

	private ManageView toView(Appointment a, Business business) {
		ServiceOffering service = services.findById(a.getServiceId()).orElseThrow();
		String staffName = staff.findById(a.getStaffId()).map(Staff::getName).orElse(null);
		Instant deadline = changeDeadline(a, business);
		boolean canChange = a.getStatus() == AppointmentStatus.CONFIRMED && !clock.instant().isAfter(deadline);
		return new ManageView(a.getId(), a.getStatus(), a.getStartsAt(), a.getEndsAt(), business.getTimezone(),
				new BusinessSummary(business.getName(), business.getSlug(), business.getPhone(), business.getAddress()),
				new Ref(service.getId(), service.getName()), new Ref(a.getStaffId(), staffName), a.getCustomerName(),
				a.getNote(), a.getPrice(), a.getCurrency(), canChange, deadline);
	}

	private Appointment byToken(String token) {
		return appointments.findByManageTokenHash(Tokens.sha256(token))
			.orElseThrow(() -> new NotFoundException("Appointment"));
	}

	private Business business(Appointment appointment) {
		return businesses.findById(appointment.getBusinessId()).orElseThrow();
	}

	private ServiceOffering activeService(Business business, long serviceId) {
		return services.findByIdAndBusinessId(serviceId, business.getId())
			.filter(ServiceOffering::isActive)
			.orElseThrow(() -> new NotFoundException("Service"));
	}
}
