package com.oglcnkrty.slotly.staff;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.oglcnkrty.slotly.business.Business;
import com.oglcnkrty.slotly.business.BusinessAccess;
import com.oglcnkrty.slotly.catalog.ServiceOffering;
import com.oglcnkrty.slotly.catalog.ServiceOfferingRepository;
import com.oglcnkrty.slotly.common.BadRequestException;
import com.oglcnkrty.slotly.common.ConflictException;
import com.oglcnkrty.slotly.common.DbErrors;
import com.oglcnkrty.slotly.common.NotFoundException;
import com.oglcnkrty.slotly.common.Tokens;
import com.oglcnkrty.slotly.config.SlotlyProperties;
import com.oglcnkrty.slotly.staff.StaffDtos.StaffRequest;
import com.oglcnkrty.slotly.staff.StaffDtos.StaffResponse;
import com.oglcnkrty.slotly.staff.StaffDtos.TimeOffRequest;
import com.oglcnkrty.slotly.staff.StaffDtos.TimeOffResponse;
import com.oglcnkrty.slotly.staff.StaffDtos.WorkingHoursEntry;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class StaffService {

	private final StaffRepository staff;
	private final TimeOffRepository timeOff;
	private final ServiceOfferingRepository services;
	private final BusinessAccess access;
	private final SlotlyProperties properties;
	private final Clock clock;

	StaffService(StaffRepository staff, TimeOffRepository timeOff, ServiceOfferingRepository services,
			BusinessAccess access, SlotlyProperties properties, Clock clock) {
		this.staff = staff;
		this.timeOff = timeOff;
		this.services = services;
		this.access = access;
		this.properties = properties;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	List<StaffResponse> list(long userId, long businessId) {
		Business business = access.owned(userId, businessId);
		Map<Long, List<Long>> servicesByStaff = new HashMap<>();
		for (ServiceOffering s : services.findByBusinessIdOrderByNameAsc(business.getId())) {
			s.getStaffIds().forEach(id -> servicesByStaff.computeIfAbsent(id, k -> new ArrayList<>()).add(s.getId()));
		}
		return staff.findByBusinessIdOrderByNameAsc(business.getId()).stream()
			.map(s -> toResponse(s, servicesByStaff.getOrDefault(s.getId(), List.of()).stream().sorted().toList()))
			.toList();
	}

	@Transactional(readOnly = true)
	StaffResponse get(long userId, long businessId, long staffId) {
		return toResponse(find(userId, businessId, staffId));
	}

	@Transactional
	StaffResponse create(long userId, long businessId, StaffRequest request) {
		Business business = access.owned(userId, businessId);
		Staff member = new Staff(business.getId(), Tokens.random(), clock.instant());
		apply(member, request);
		staff.saveAndFlush(member);
		assignServices(business, member, request.serviceIds());
		return toResponse(member);
	}

	@Transactional
	StaffResponse update(long userId, long businessId, long staffId, StaffRequest request) {
		Staff member = find(userId, businessId, staffId);
		apply(member, request);
		assignServices(access.owned(userId, businessId), member, request.serviceIds());
		return toResponse(member);
	}

	@Transactional
	void delete(long userId, long businessId, long staffId) {
		Staff member = find(userId, businessId, staffId);
		services.findByBusinessIdOrderByNameAsc(businessId).forEach(s -> s.getStaffIds().remove(member.getId()));
		try {
			staff.delete(member);
			staff.flush();
		}
		catch (DataIntegrityViolationException e) {
			if (DbErrors.FOREIGN_KEY_VIOLATION.equals(DbErrors.sqlState(e))) {
				throw new ConflictException("This staff member has appointments; deactivate them instead");
			}
			throw e;
		}
	}

	/** Replaces the whole week; intervals of the same day must not overlap. */
	@Transactional
	StaffResponse replaceWorkingHours(long userId, long businessId, long staffId, List<WorkingHoursEntry> hours) {
		Staff member = find(userId, businessId, staffId);
		Map<DayOfWeek, List<WorkingHoursEntry>> byDay = hours.stream()
			.collect(Collectors.groupingBy(WorkingHoursEntry::dayOfWeek));
		for (List<WorkingHoursEntry> day : byDay.values()) {
			List<WorkingHoursEntry> sorted = day.stream().sorted(Comparator.comparing(WorkingHoursEntry::start)).toList();
			for (int i = 0; i < sorted.size(); i++) {
				WorkingHoursEntry entry = sorted.get(i);
				if (!entry.end().equals(LocalTime.MIDNIGHT) && !entry.start().isBefore(entry.end())) {
					throw new BadRequestException("Working hours must end after they start (" + entry.dayOfWeek() + ")");
				}
				if (i > 0) {
					WorkingHoursEntry previous = sorted.get(i - 1);
					if (previous.end().equals(LocalTime.MIDNIGHT) || previous.end().isAfter(entry.start())) {
						throw new BadRequestException("Working hours overlap on " + entry.dayOfWeek());
					}
				}
			}
		}
		member.getWorkingHours().clear();
		hours.stream()
			.sorted(Comparator.comparing(WorkingHoursEntry::dayOfWeek).thenComparing(WorkingHoursEntry::start))
			.forEach(h -> member.getWorkingHours().add(new WorkingHours(h.dayOfWeek(), h.start(), h.end())));
		return toResponse(member);
	}

	@Transactional
	StaffResponse rotateIcalToken(long userId, long businessId, long staffId) {
		Staff member = find(userId, businessId, staffId);
		member.setIcalToken(Tokens.random());
		return toResponse(member);
	}

	@Transactional(readOnly = true)
	List<TimeOffResponse> listTimeOff(long userId, long businessId, long staffId) {
		Staff member = find(userId, businessId, staffId);
		return timeOff.findByStaffIdOrderByStartDateAsc(member.getId()).stream().map(TimeOffResponse::of).toList();
	}

	@Transactional
	TimeOffResponse addTimeOff(long userId, long businessId, long staffId, TimeOffRequest r) {
		Staff member = find(userId, businessId, staffId);
		TimeOff entry = new TimeOff(member.getId(), r.startDate(), r.endDate(), r.startTime(), r.endTime(),
				r.reason() == null || r.reason().isBlank() ? null : r.reason().trim(), clock.instant());
		var engine = entry.toEngine();
		if (!engine.start().isBefore(engine.end())) {
			throw new BadRequestException("Time off must end after it starts");
		}
		return TimeOffResponse.of(timeOff.save(entry));
	}

	@Transactional
	void deleteTimeOff(long userId, long businessId, long staffId, long timeOffId) {
		Staff member = find(userId, businessId, staffId);
		timeOff.delete(timeOff.findByIdAndStaffId(timeOffId, member.getId())
			.orElseThrow(() -> new NotFoundException("Time off")));
	}

	private Staff find(long userId, long businessId, long staffId) {
		Business business = access.owned(userId, businessId);
		return staff.findByIdAndBusinessId(staffId, business.getId()).orElseThrow(() -> new NotFoundException("Staff"));
	}

	private void apply(Staff member, StaffRequest r) {
		member.setName(r.name().trim());
		member.setEmail(r.email() == null || r.email().isBlank() ? null : r.email().trim());
		if (r.active() != null) {
			member.setActive(r.active());
		}
	}

	private void assignServices(Business business, Staff member, Set<Long> serviceIds) {
		if (serviceIds == null) {
			return;
		}
		List<ServiceOffering> all = services.findByBusinessIdOrderByNameAsc(business.getId());
		Set<Long> known = all.stream().map(ServiceOffering::getId).collect(Collectors.toSet());
		if (!known.containsAll(serviceIds)) {
			throw new BadRequestException("Unknown service");
		}
		for (ServiceOffering s : all) {
			if (serviceIds.contains(s.getId())) {
				s.getStaffIds().add(member.getId());
			}
			else {
				s.getStaffIds().remove(member.getId());
			}
		}
	}

	private StaffResponse toResponse(Staff s) {
		return toResponse(s, services.findIdsByStaffId(s.getId()));
	}

	private StaffResponse toResponse(Staff s, List<Long> serviceIds) {
		List<WorkingHoursEntry> hours = s.getWorkingHours().stream()
			.map(h -> new WorkingHoursEntry(h.getDayOfWeek(), h.getStartTime(), h.getEndTime()))
			.sorted(Comparator.comparing(WorkingHoursEntry::dayOfWeek).thenComparing(WorkingHoursEntry::start))
			.toList();
		return new StaffResponse(s.getId(), s.getName(), s.getEmail(), s.isActive(),
				properties.apiUrl() + "/ical/" + s.getIcalToken() + ".ics", serviceIds, hours);
	}
}
