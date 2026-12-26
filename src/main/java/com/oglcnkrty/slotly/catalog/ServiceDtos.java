package com.oglcnkrty.slotly.catalog;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class ServiceDtos {

	private ServiceDtos() {
	}

	public record ServiceRequest(
			@NotBlank @Size(max = 120) String name,
			@Size(max = 1000) String description,
			@NotNull @Min(5) @Max(720) Integer durationMinutes,
			@Min(0) @Max(240) Integer bufferAfterMinutes,
			@NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal price,
			@Pattern(regexp = "[A-Z]{3}", message = "ISO 4217 code such as TRY") String currency,
			Boolean active,
			Set<Long> staffIds) {
	}

	public record ServiceResponse(Long id, String name, String description, int durationMinutes,
			int bufferAfterMinutes, BigDecimal price, String currency, boolean active, List<Long> staffIds) {

		public static ServiceResponse of(ServiceOffering s) {
			return new ServiceResponse(s.getId(), s.getName(), s.getDescription(), s.getDurationMinutes(),
					s.getBufferAfterMinutes(), s.getPrice(), s.getCurrency(), s.isActive(),
					s.getStaffIds().stream().sorted().toList());
		}
	}
}
