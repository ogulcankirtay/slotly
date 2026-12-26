package com.oglcnkrty.slotly.business;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import com.oglcnkrty.slotly.business.BusinessDtos.BusinessRequest;
import com.oglcnkrty.slotly.business.BusinessDtos.BusinessResponse;
import com.oglcnkrty.slotly.common.BadRequestException;
import com.oglcnkrty.slotly.common.ConflictException;
import com.oglcnkrty.slotly.config.SlotlyProperties;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class BusinessService {

	/** Slugs that would collide with fixed public routes. */
	private static final Set<String> RESERVED_SLUGS = Set.of("manage", "api", "admin", "login", "register", "book",
			"ical", "static", "assets", "dashboard");

	private final BusinessRepository businesses;
	private final BusinessAccess access;
	private final SlotlyProperties properties;
	private final Clock clock;

	BusinessService(BusinessRepository businesses, BusinessAccess access, SlotlyProperties properties, Clock clock) {
		this.businesses = businesses;
		this.access = access;
		this.properties = properties;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	List<BusinessResponse> list(long userId) {
		return businesses.findByOwnerIdOrderByNameAsc(userId).stream().map(this::toResponse).toList();
	}

	@Transactional(readOnly = true)
	BusinessResponse get(long userId, long businessId) {
		return toResponse(access.owned(userId, businessId));
	}

	@Transactional
	BusinessResponse create(long userId, BusinessRequest request) {
		Business business = new Business(userId, clock.instant());
		business.setSlotStepMinutes(15);
		business.setMinNoticeMinutes(120);
		business.setMaxDaysAhead(60);
		business.setCancellationCutoffHours(12);
		apply(business, request);
		return toResponse(businesses.saveAndFlush(business));
	}

	@Transactional
	BusinessResponse update(long userId, long businessId, BusinessRequest request) {
		Business business = access.owned(userId, businessId);
		apply(business, request);
		return toResponse(businesses.saveAndFlush(business));
	}

	private void apply(Business business, BusinessRequest r) {
		String slug = r.slug().trim();
		if (RESERVED_SLUGS.contains(slug)) {
			throw new BadRequestException("This slug is reserved");
		}
		if (!slug.equals(business.getSlug()) && businesses.existsBySlug(slug)) {
			throw new ConflictException("This slug is already taken");
		}
		business.setSlug(slug);
		business.setName(r.name().trim());
		business.setTimezone(validZone(r.timezone().trim()));
		business.setPhone(blankToNull(r.phone()));
		business.setAddress(blankToNull(r.address()));
		if (r.slotStepMinutes() != null) {
			business.setSlotStepMinutes(r.slotStepMinutes());
		}
		if (r.minNoticeMinutes() != null) {
			business.setMinNoticeMinutes(r.minNoticeMinutes());
		}
		if (r.maxDaysAhead() != null) {
			business.setMaxDaysAhead(r.maxDaysAhead());
		}
		if (r.cancellationCutoffHours() != null) {
			business.setCancellationCutoffHours(r.cancellationCutoffHours());
		}
	}

	/** Only region-based IANA ids: a fixed offset like "+03:00" would silently ignore DST. */
	private static String validZone(String timezone) {
		try {
			ZoneId zone = ZoneId.of(timezone);
			if (!timezone.contains("/") && !"UTC".equals(timezone)) {
				throw new BadRequestException("timezone must be an IANA id such as Europe/Istanbul");
			}
			return zone.getId();
		}
		catch (DateTimeException e) {
			throw new BadRequestException("Unknown timezone: " + timezone);
		}
	}

	static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}

	private BusinessResponse toResponse(Business b) {
		return new BusinessResponse(b.getId(), b.getName(), b.getSlug(), b.getTimezone(), b.getPhone(), b.getAddress(),
				b.getSlotStepMinutes(), b.getMinNoticeMinutes(), b.getMaxDaysAhead(), b.getCancellationCutoffHours(),
				properties.publicUrl() + "/book/" + b.getSlug(), b.getCreatedAt());
	}
}
