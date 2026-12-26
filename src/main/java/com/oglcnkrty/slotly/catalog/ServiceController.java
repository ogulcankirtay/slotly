package com.oglcnkrty.slotly.catalog;

import java.util.List;

import com.oglcnkrty.slotly.catalog.ServiceDtos.ServiceRequest;
import com.oglcnkrty.slotly.catalog.ServiceDtos.ServiceResponse;
import com.oglcnkrty.slotly.common.CurrentUser;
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
@RequestMapping("/api/businesses/{businessId}/services")
class ServiceController {

	private final CatalogService catalog;

	ServiceController(CatalogService catalog) {
		this.catalog = catalog;
	}

	@GetMapping
	List<ServiceResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId) {
		return catalog.list(CurrentUser.id(jwt), businessId);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	ServiceResponse create(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@Valid @RequestBody ServiceRequest request) {
		return catalog.create(CurrentUser.id(jwt), businessId, request);
	}

	@GetMapping("/{serviceId}")
	ServiceResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId, @PathVariable long serviceId) {
		return catalog.get(CurrentUser.id(jwt), businessId, serviceId);
	}

	@PutMapping("/{serviceId}")
	ServiceResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId,
			@PathVariable long serviceId, @Valid @RequestBody ServiceRequest request) {
		return catalog.update(CurrentUser.id(jwt), businessId, serviceId, request);
	}

	@DeleteMapping("/{serviceId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long businessId, @PathVariable long serviceId) {
		catalog.delete(CurrentUser.id(jwt), businessId, serviceId);
	}
}
