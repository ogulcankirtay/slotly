package com.oglcnkrty.slotly.ratelimit;

import java.io.IOException;
import java.time.Clock;

import com.oglcnkrty.slotly.config.SlotlyProperties;
import com.oglcnkrty.slotly.ratelimit.TokenBucketRateLimiter.Decision;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limits public POST endpoints (booking, cancel, reschedule) per client IP and answers
 * 429 with {@code Retry-After} when the bucket is empty. Reads are not limited: the booking
 * page polls availability and those requests change nothing.
 */
@Component
class RateLimitFilter extends OncePerRequestFilter {

	private final SlotlyProperties.RateLimit settings;
	private final TokenBucketRateLimiter limiter;
	private final MeterRegistry meters;

	@Autowired
	RateLimitFilter(SlotlyProperties properties, Clock clock, MeterRegistry meters) {
		this(properties.rateLimit(), clock, meters);
	}

	RateLimitFilter(SlotlyProperties.RateLimit settings, Clock clock, MeterRegistry meters) {
		this.settings = settings;
		this.limiter = new TokenBucketRateLimiter(settings.capacity(), settings.period(), clock);
		this.meters = meters;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !settings.enabled() || !"POST".equals(request.getMethod())
				|| !request.getRequestURI().startsWith("/api/public/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Decision decision = limiter.tryAcquire(clientIp(request));
		if (decision.allowed()) {
			chain.doFilter(request, response);
			return;
		}
		meters.counter("slotly.rate_limit.rejected").increment();
		long seconds = Math.max(1, (decision.retryAfter().toMillis() + 999) / 1000);
		response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
		response.setHeader("Retry-After", String.valueOf(seconds));
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.getWriter().write("""
				{"type":"about:blank","title":"Too Many Requests","status":429,\
				"detail":"Too many requests, try again in %d seconds"}""".formatted(seconds));
	}

	private String clientIp(HttpServletRequest request) {
		if (settings.trustForwardedFor()) {
			String forwarded = request.getHeader("X-Forwarded-For");
			if (forwarded != null && !forwarded.isBlank()) {
				return forwarded.split(",")[0].trim();
			}
		}
		return request.getRemoteAddr();
	}
}
