package com.oglcnkrty.slotly.booking;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.oglcnkrty.slotly.common.ConflictException;
import com.oglcnkrty.slotly.common.Tokens;
import com.oglcnkrty.slotly.common.UnprocessableException;
import com.oglcnkrty.slotly.config.SlotlyProperties;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotency keys for "create" requests, so a client that retries after a timeout gets
 * the original response instead of a second booking.
 *
 * <p>The key row is inserted at the start of the booking transaction and its response is
 * filled in at the end, so the key commits if and only if the booking does:
 * <ul>
 * <li>A concurrent request with the same key blocks on the primary key until the first
 * transaction ends, then either sees the stored response (commit) or proceeds itself
 * (rollback). No "in progress" state is ever visible.</li>
 * <li>A failed attempt (slot taken, validation error) leaves no row behind, so the client
 * may retry with the same key.</li>
 * <li>The same key with a different body is a client bug and answers 422.</li>
 * </ul>
 *
 * <p>The stored response contains the customer's manage token. It is encrypted with
 * AES-GCM under a key derived from the client's idempotency key and the server secret, and
 * only a hash of the idempotency key is stored, so the table alone reveals nothing.
 */
@Component
class IdempotencyStore {

	private static final SecureRandom RANDOM = new SecureRandom();
	private static final int IV_BYTES = 12;

	private final JdbcTemplate jdbc;
	private final SlotlyProperties properties;
	private final Clock clock;

	IdempotencyStore(JdbcTemplate jdbc, SlotlyProperties properties, Clock clock) {
		this.jdbc = jdbc;
		this.properties = properties;
		this.clock = clock;
	}

	/**
	 * Claims the key for this request. Returns the stored response body when the key was
	 * already used for an identical request, empty when the caller should go ahead.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	Optional<String> begin(String scope, String key, String requestHash) {
		Instant now = clock.instant();
		String keyHash = Tokens.sha256(key);
		jdbc.update("DELETE FROM idempotency_keys WHERE scope = ? AND key_hash = ? AND expires_at <= ?", scope, keyHash,
				Timestamp.from(now));
		int inserted = jdbc.update("""
				INSERT INTO idempotency_keys (scope, key_hash, request_hash, created_at, expires_at)
				VALUES (?, ?, ?, ?, ?)
				ON CONFLICT (scope, key_hash) DO NOTHING""", scope, keyHash, requestHash, Timestamp.from(now),
				Timestamp.from(now.plus(properties.booking().idempotencyTtl())));
		if (inserted == 1) {
			return Optional.empty();
		}
		record Stored(String requestHash, String body) {
		}
		List<Stored> rows = jdbc.query("SELECT request_hash, response_body FROM idempotency_keys WHERE scope = ? AND key_hash = ?",
				(rs, i) -> new Stored(rs.getString("request_hash"), rs.getString("response_body")), scope, keyHash);
		if (rows.isEmpty() || rows.getFirst().body() == null) {
			// only possible if the row vanished or was written outside this protocol
			throw new ConflictException("A request with this Idempotency-Key is being processed, retry shortly");
		}
		if (!rows.getFirst().requestHash().equals(requestHash)) {
			throw new UnprocessableException("This Idempotency-Key was already used with a different request");
		}
		return Optional.of(decrypt(key, rows.getFirst().body()));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	void complete(String scope, String key, int status, String responseBody) {
		jdbc.update("UPDATE idempotency_keys SET response_status = ?, response_body = ? WHERE scope = ? AND key_hash = ?",
				status, encrypt(key, responseBody), scope, Tokens.sha256(key));
	}

	private String encrypt(String key, String plain) {
		try {
			byte[] iv = new byte[IV_BYTES];
			RANDOM.nextBytes(iv);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, aesKey(key), new GCMParameterSpec(128, iv));
			byte[] sealed = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
			return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + sealed.length).put(iv).put(sealed).array());
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private String decrypt(String key, String stored) {
		try {
			byte[] bytes = Base64.getDecoder().decode(stored);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, aesKey(key), new GCMParameterSpec(128, bytes, 0, IV_BYTES));
			return new String(cipher.doFinal(bytes, IV_BYTES, bytes.length - IV_BYTES), StandardCharsets.UTF_8);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private SecretKeySpec aesKey(String idempotencyKey) throws GeneralSecurityException {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(properties.jwt().secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		mac.update("slotly-idempotency:".getBytes(StandardCharsets.UTF_8));
		return new SecretKeySpec(mac.doFinal(idempotencyKey.getBytes(StandardCharsets.UTF_8)), "AES");
	}
}
