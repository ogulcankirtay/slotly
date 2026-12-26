package com.oglcnkrty.slotly.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import com.oglcnkrty.slotly.MutableClock;
import com.oglcnkrty.slotly.config.SlotlyProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

	final MutableClock clock = new MutableClock(Instant.parse("2027-01-01T10:00:00Z"));
	final SimpleMeterRegistry meters = new SimpleMeterRegistry();
	final RateLimitFilter filter = new RateLimitFilter(new SlotlyProperties.RateLimit(true, 3, Duration.ofMinutes(1), false),
			clock, meters);

	MockHttpServletResponse send(String method, String uri, String ip) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
		request.setRemoteAddr(ip);
		request.addHeader("X-Forwarded-For", "9.9.9.9");
		MockHttpServletResponse response = new MockHttpServletResponse();
		filter.doFilter(request, response, new MockFilterChain());
		return response;
	}

	@Test
	void publicPostsBeyondTheLimitGet429WithRetryAfter() throws Exception {
		for (int i = 0; i < 3; i++) {
			assertThat(send("POST", "/api/public/salon/appointments", "10.0.0.1").getStatus()).isEqualTo(200);
		}
		MockHttpServletResponse limited = send("POST", "/api/public/salon/appointments", "10.0.0.1");

		assertThat(limited.getStatus()).isEqualTo(429);
		assertThat(limited.getHeader("Retry-After")).isEqualTo("20");
		assertThat(limited.getContentType()).isEqualTo("application/problem+json");
		assertThat(limited.getContentAsString()).contains("\"status\":429");
		assertThat(meters.counter("slotly.rate_limit.rejected").count()).isEqualTo(1);

		clock.advance(Duration.ofSeconds(20));
		assertThat(send("POST", "/api/public/salon/appointments", "10.0.0.1").getStatus()).isEqualTo(200);
	}

	@Test
	void otherClientsAndOtherEndpointsAreNotAffected() throws Exception {
		for (int i = 0; i < 4; i++) {
			send("POST", "/api/public/manage/abc/cancel", "10.0.0.1");
		}
		assertThat(send("POST", "/api/public/manage/abc/cancel", "10.0.0.1").getStatus()).isEqualTo(429);
		assertThat(send("POST", "/api/public/manage/abc/cancel", "10.0.0.2").getStatus()).isEqualTo(200);
		assertThat(send("GET", "/api/public/salon/availability", "10.0.0.1").getStatus()).isEqualTo(200);
		assertThat(send("POST", "/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
	}

	@Test
	void forwardedForIsIgnoredUnlessTrusted() throws Exception {
		// every request claims X-Forwarded-For 9.9.9.9, but only the socket address counts
		for (int i = 0; i < 3; i++) {
			send("POST", "/api/public/salon/appointments", "10.0.0." + i);
		}
		assertThat(send("POST", "/api/public/salon/appointments", "10.0.0.99").getStatus()).isEqualTo(200);
	}
}
