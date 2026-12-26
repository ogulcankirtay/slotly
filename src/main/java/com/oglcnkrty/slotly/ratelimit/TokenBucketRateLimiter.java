package com.oglcnkrty.slotly.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Classic token bucket per key: {@code capacity} tokens, refilled continuously at
 * {@code capacity / period}. Allows short bursts while capping the sustained rate.
 *
 * <p>State lives in this JVM only, so with N instances behind a load balancer a client can
 * get up to N times the limit. That is acceptable for its purpose (stopping a script from
 * filling a calendar with fake bookings); a shared limit would need Redis or the database.
 */
public class TokenBucketRateLimiter {

	/** Idle buckets are dropped once the map grows past this, so memory stays bounded. */
	private static final int CLEANUP_THRESHOLD = 10_000;

	private final long capacity;
	private final long periodMillis;
	private final Clock clock;
	private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

	public TokenBucketRateLimiter(int capacity, Duration period, Clock clock) {
		if (capacity <= 0 || period.toMillis() <= 0) {
			throw new IllegalArgumentException("capacity and period must be positive");
		}
		this.capacity = capacity;
		this.periodMillis = period.toMillis();
		this.clock = clock;
	}

	/** The outcome of one attempt; {@code retryAfter} is zero when allowed. */
	public record Decision(boolean allowed, Duration retryAfter) {
	}

	public Decision tryAcquire(String key) {
		long now = clock.millis();
		if (buckets.size() > CLEANUP_THRESHOLD) {
			buckets.values().removeIf(b -> b.isFull(now));
		}
		return buckets.computeIfAbsent(key, k -> new Bucket(now)).take(now);
	}

	/**
	 * Integer arithmetic, no floating-point drift: one token is {@code periodMillis} units and
	 * every elapsed millisecond adds {@code capacity} units.
	 */
	private final class Bucket {

		private long units;
		private long updatedAt;

		Bucket(long now) {
			this.units = capacity * periodMillis;
			this.updatedAt = now;
		}

		synchronized Decision take(long now) {
			refill(now);
			if (units >= periodMillis) {
				units -= periodMillis;
				return new Decision(true, Duration.ZERO);
			}
			long missing = periodMillis - units;
			return new Decision(false, Duration.ofMillis((missing + capacity - 1) / capacity));
		}

		synchronized boolean isFull(long now) {
			refill(now);
			return units >= capacity * periodMillis;
		}

		private void refill(long now) {
			if (now > updatedAt) {
				units = Math.min(capacity * periodMillis, units + (now - updatedAt) * capacity);
				updatedAt = now;
			}
		}
	}
}
