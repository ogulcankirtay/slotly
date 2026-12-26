package com.oglcnkrty.slotly.staff;

import java.util.List;

import com.oglcnkrty.slotly.common.CurrentUser;
import com.oglcnkrty.slotly.staff.StaffDtos.StaffRequest;
import com.oglcnkrty.slotly.staff.StaffDtos.StaffResponse;
import com.oglcnkrty.slotly.staff.StaffDtos.TimeOffRequest;
import com.oglcnkrty.slotly.staff.StaffDtos.TimeOffResponse;
import com.oglcnkrty.slotly.staff.StaffDtos.WorkingHoursRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/businesses/{businessId}/staff")
class StaffController {

	private final StaffService service;

	StaffController(StaffService service) {
		this.service = service;
	}

	@GetMapping
	List<StaffResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId) {
		return service.list(CurrentUser.id(jwt), businessId);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	StaffResponse create(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@Valid @RequestBody StaffRequest request) {
		return service.create(CurrentUser.id(jwt), businessId, request);
	}

	@GetMapping("/{staffId}")
	StaffResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId, @PathVariable long staffId) {
		return service.get(CurrentUser.id(jwt), businessId, staffId);
	}

	@PutMapping("/{staffId}")
	StaffResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId, @PathVariable long staffId,
			@Valid @RequestBody StaffRequest request) {
		return service.update(CurrentUser.id(jwt), businessId, staffId, request);
	}

	@DeleteMapping("/{staffId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId, @PathVariable long staffId) {
		service.delete(CurrentUser.id(jwt), businessId, staffId);
	}

	@PutMapping("/{staffId}/working-hours")
	StaffResponse workingHours(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@PathVariable long staffId, @Valid @RequestBody WorkingHoursRequest request) {
		return service.replaceWorkingHours(CurrentUser.id(jwt), businessId, staffId, request.hours());
	}

	@PostMapping("/{staffId}/ical-token")
	StaffResponse rotateIcalToken(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@PathVariable long staffId) {
		return service.rotateIcalToken(CurrentUser.id(jwt), businessId, staffId);
	}

	@GetMapping("/{staffId}/time-off")
	List<TimeOffResponse> timeOff(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@PathVariable long staffId) {
		return service.listTimeOff(CurrentUser.id(jwt), businessId, staffId);
	}

	@PostMapping("/{staffId}/time-off")
	@ResponseStatus(HttpStatus.CREATED)
	TimeOffResponse addTimeOff(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@PathVariable long staffId, @Valid @RequestBody TimeOffRequest request) {
		return service.addTimeOff(CurrentUser.id(jwt), businessId, staffId, request);
	}

	@DeleteMapping("/{staffId}/time-off/{timeOffId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteTimeOff(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId, @PathVariable long staffId,
			@PathVariable long timeOffId) {
		service.deleteTimeOff(CurrentUser.id(jwt), businessId, staffId, timeOffId);
	}
}
