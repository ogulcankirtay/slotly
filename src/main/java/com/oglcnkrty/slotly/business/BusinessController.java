package com.oglcnkrty.slotly.business;

import java.util.List;

import com.oglcnkrty.slotly.business.BusinessDtos.BusinessRequest;
import com.oglcnkrty.slotly.business.BusinessDtos.BusinessResponse;
import com.oglcnkrty.slotly.common.CurrentUser;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/businesses")
class BusinessController {

	private final BusinessService service;

	BusinessController(BusinessService service) {
		this.service = service;
	}

	@GetMapping
	List<BusinessResponse> list(@AuthenticationPrincipal Jwt jwt) {
		return service.list(CurrentUser.id(jwt));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	BusinessResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BusinessRequest request) {
		return service.create(CurrentUser.id(jwt), request);
	}

	@GetMapping("/{businessId}")
	BusinessResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId) {
		return service.get(CurrentUser.id(jwt), businessId);
	}

	@PutMapping("/{businessId}")
	BusinessResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@Valid @RequestBody BusinessRequest request) {
		return service.update(CurrentUser.id(jwt), businessId, request);
	}
}
