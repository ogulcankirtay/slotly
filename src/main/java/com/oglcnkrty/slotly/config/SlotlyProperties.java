package com.oglcnkrty.slotly.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * All application settings live under the {@code slotly.*} prefix.
 */
@ConfigurationProperties("slotly")
public record SlotlyProperties(
		/** Base URL of the web app: booking pages and customer manage links point here. */
		@DefaultValue("http://localhost:5173") String publicUrl,
		/** Base URL of this API: used for the staff iCal feed URLs calendar apps subscribe to. */
		@DefaultValue("http://localhost:8080") String apiUrl,
		@DefaultValue Jwt jwt,
		@DefaultValue Booking booking,
		@DefaultValue RateLimit rateLimit,
		@DefaultValue Notifications notifications,
		@DefaultValue Reminders reminders) {

	public record Jwt(
			@DefaultValue("dev-only-secret-change-me-dev-only-secret-change-me") String secret,
			@DefaultValue("15m") Duration accessTokenTtl,
			@DefaultValue("30d") Duration refreshTokenTtl) {
	}

	public record Booking(
			/** How long an Idempotency-Key is remembered. */
			@DefaultValue("24h") Duration idempotencyTtl) {
	}

	/**
	 * Token bucket per client IP for public POST endpoints. Buckets live in memory, so the
	 * limit applies per application instance.
	 */
	public record RateLimit(
			@DefaultValue("true") boolean enabled,
			/** Requests allowed in a burst; the bucket refills at capacity per period. */
			@DefaultValue("10") int capacity,
			@DefaultValue("1m") Duration period,
			/**
			 * Use the first X-Forwarded-For address as the client IP. Only enable behind a
			 * reverse proxy that overwrites the header, otherwise clients can spoof it.
			 */
			@DefaultValue("false") boolean trustForwardedFor) {
	}

	public record Notifications(
			@DefaultValue("bookings@slotly.local") String fromAddress,
			@DefaultValue("6") int maxAttempts,
			@DefaultValue("2s") Duration pollInterval,
			@DefaultValue Sms sms) {
	}

	public record Sms(
			/** Whether SMS messages are written to the outbox at all. */
			@DefaultValue("true") boolean enabled,
			/**
			 * Which {@code SmsSender} to use. {@code log} only logs; a real provider is added
			 * as another {@code SmsSender} bean selected by this value.
			 */
			@DefaultValue("log") String provider) {
	}

	public record Reminders(
			@DefaultValue("1m") Duration pollInterval,
			@DefaultValue("100") int batchSize) {
	}
}
