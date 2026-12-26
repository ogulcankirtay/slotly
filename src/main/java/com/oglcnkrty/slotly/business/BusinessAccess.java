package com.oglcnkrty.slotly.business;

import com.oglcnkrty.slotly.common.NotFoundException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one place that turns "user X asks about business Y" into a business or a 404.
 *
 * <p>Every admin endpoint is scoped under {@code /api/businesses/{businessId}} and starts
 * here; child resources (services, staff, appointments) are then always loaded by
 * {@code (id, businessId)}. A business that exists but belongs to someone else answers
 * 404, not 403, so ids of other tenants cannot even be probed.
 */
@Component
public class BusinessAccess {

	private final BusinessRepository businesses;

	BusinessAccess(BusinessRepository businesses) {
		this.businesses = businesses;
	}

	@Transactional(readOnly = true)
	public Business owned(long userId, long businessId) {
		return businesses.findByIdAndOwnerId(businessId, userId).orElseThrow(() -> new NotFoundException("Business"));
	}

	@Transactional(readOnly = true)
	public Business bySlug(String slug) {
		return businesses.findBySlug(slug).orElseThrow(() -> new NotFoundException("Business"));
	}
}
