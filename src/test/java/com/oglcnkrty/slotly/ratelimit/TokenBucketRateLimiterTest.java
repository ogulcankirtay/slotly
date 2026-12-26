package com.oglcnkrty.slotly.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import com.oglcnkrty.slotly.MutableClock;
import org.junit.jupiter.api.Test;

class TokenBucketRateLimiterTest {

	final MutableClock clock = new MutableClock(Instant.parse("2027-01-01T10:00:00Z"));
	final TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(10, Duration.ofMinutes(1), clock);

	@Test
	void allowsABurstUpToCapacityThenRejects() {
		for (int i = 0; i < 10; i++) {
			assertThat(limiter.tryAcquire("1.2.3.4").allowed()).isTrue();
		}
		var rejected = limiter.tryAcquire("1.2.3.4");
		assertThat(rejected.allowed()).isFalse();
		// one token every 6 seconds
		assertThat(rejected.retryAfter()).isEqualTo(Duration.ofSeconds(6));
	}

	@Test
	void refillsContinuously() {
		for (int i = 0; i < 10; i++) {
			limiter.tryAcquire("1.2.3.4");
		}
		clock.advance(Duration.ofSeconds(5));
		assertThat(limiter.tryAcquire("1.2.3.4").allowed()).isFalse();
		clock.advance(Duration.ofSeconds(1));
		assertThat(limiter.tryAcquire("1.2.3.4").allowed()).isTrue();
		assertThat(limiter.tryAcquire("1.2.3.4").allowed()).isFalse();
	}

	@Test
	void neverRefillsBeyondCapacity() {
		clock.advance(Duration.ofHours(1));
		for (int i = 0; i < 10; i++) {
			assertThat(limiter.tryAcquire("1.2.3.4").allowed()).isTrue();
		}
		assertThat(limiter.tryAcquire("1.2.3.4").allowed()).isFalse();
	}

	@Test
	void keysHaveSeparateBuckets() {
		for (int i = 0; i < 10; i++) {
			limiter.tryAcquire("1.2.3.4");
		}
		assertThat(limiter.tryAcquire("1.2.3.4").allowed()).isFalse();
		assertThat(limiter.tryAcquire("5.6.7.8").allowed()).isTrue();
	}
}
