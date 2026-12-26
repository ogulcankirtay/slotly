package com.oglcnkrty.slotly.business;

import java.time.Instant;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class BusinessDtos {

	private BusinessDtos() {
	}

	/** Rule fields are optional on create (defaults apply) and on update (kept as they are). */
	public record BusinessRequest(
			@NotBlank @Size(max = 120) String name,
			@NotBlank @Pattern(regexp = "[a-z0-9](?:[a-z0-9-]{1,58}[a-z0-9])",
					message = "3-60 lowercase letters, digits or dashes, not starting or ending with a dash") String slug,
			@NotBlank @Size(max = 64) String timezone,
			@Size(max = 40) String phone,
			@Size(max = 300) String address,
			@Min(5) @Max(240) Integer slotStepMinutes,
			@Min(0) @Max(43_200) Integer minNoticeMinutes,
			@Min(1) @Max(365) Integer maxDaysAhead,
			@Min(0) @Max(720) Integer cancellationCutoffHours) {
	}

	public record BusinessResponse(Long id, String name, String slug, String timezone, String phone, String address,
			int slotStepMinutes, int minNoticeMinutes, int maxDaysAhead, int cancellationCutoffHours,
			String bookingUrl, Instant createdAt) {
	}
}
