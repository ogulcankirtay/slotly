package com.oglcnkrty.slotly.catalog;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.Set;

import com.oglcnkrty.slotly.business.Business;
import com.oglcnkrty.slotly.business.BusinessAccess;
import com.oglcnkrty.slotly.catalog.ServiceDtos.ServiceRequest;
import com.oglcnkrty.slotly.catalog.ServiceDtos.ServiceResponse;
import com.oglcnkrty.slotly.common.BadRequestException;
import com.oglcnkrty.slotly.common.ConflictException;
import com.oglcnkrty.slotly.common.DbErrors;
import com.oglcnkrty.slotly.common.NotFoundException;
import com.oglcnkrty.slotly.staff.StaffRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CatalogService {

	private final ServiceOfferingRepository services;
	private final StaffRepository staff;
	private final BusinessAccess access;
	private final Clock clock;

	CatalogService(ServiceOfferingRepository services, StaffRepository staff, BusinessAccess access, Clock clock) {
		this.services = services;
		this.staff = staff;
		this.access = access;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	List<ServiceResponse> list(long userId, long businessId) {
		Business business = access.owned(userId, businessId);
		return services.findByBusinessIdOrderByNameAsc(business.getId()).stream().map(ServiceResponse::of).toList();
	}

	@Transactional(readOnly = true)
	ServiceResponse get(long userId, long businessId, long serviceId) {
		return ServiceResponse.of(find(userId, businessId, serviceId));
	}

	@Transactional
	ServiceResponse create(long userId, long businessId, ServiceRequest request) {
		Business business = access.owned(userId, businessId);
		ServiceOffering service = new ServiceOffering(business.getId(), clock.instant());
		apply(service, request);
		return ServiceResponse.of(services.save(service));
	}

	@Transactional
	ServiceResponse update(long userId, long businessId, long serviceId, ServiceRequest request) {
		ServiceOffering service = find(userId, businessId, serviceId);
		apply(service, request);
		return ServiceResponse.of(service);
	}

	/** Services with booking history cannot be deleted (prices are snapshotted, but the link stays). */
	@Transactional
	void delete(long userId, long businessId, long serviceId) {
		try {
			services.delete(find(userId, businessId, serviceId));
			services.flush();
		}
		catch (DataIntegrityViolationException e) {
			if (DbErrors.FOREIGN_KEY_VIOLATION.equals(DbErrors.sqlState(e))) {
				throw new ConflictException("This service has appointments; deactivate it instead");
			}
			throw e;
		}
	}

	private ServiceOffering find(long userId, long businessId, long serviceId) {
		Business business = access.owned(userId, businessId);
		return services.findByIdAndBusinessId(serviceId, business.getId())
			.orElseThrow(() -> new NotFoundException("Service"));
	}

	private void apply(ServiceOffering service, ServiceRequest r) {
		service.setName(r.name().trim());
		service.setDescription(r.description() == null || r.description().isBlank() ? null : r.description().trim());
		service.setDurationMinutes(r.durationMinutes());
		service.setBufferAfterMinutes(r.bufferAfterMinutes() == null ? 0 : r.bufferAfterMinutes());
		service.setPrice(r.price().setScale(2, RoundingMode.HALF_UP));
		service.setCurrency(r.currency() == null ? "TRY" : r.currency());
		if (r.active() != null) {
			service.setActive(r.active());
		}
		if (r.staffIds() != null) {
			Set<Long> ids = r.staffIds();
			// staff of another business must not be attachable by guessing ids
			if (!ids.isEmpty() && staff.countByBusinessIdAndIdIn(service.getBusinessId(), ids) != ids.size()) {
				throw new BadRequestException("Unknown staff member");
			}
			service.getStaffIds().clear();
			service.getStaffIds().addAll(ids);
		}
		if (service.getPrice().compareTo(BigDecimal.ZERO) < 0) {
			throw new BadRequestException("price must not be negative");
		}
	}
}
