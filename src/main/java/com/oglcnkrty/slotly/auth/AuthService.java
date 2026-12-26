package com.oglcnkrty.slotly.auth;

import java.time.Clock;
import java.time.Instant;

import com.oglcnkrty.slotly.auth.AuthDtos.LoginRequest;
import com.oglcnkrty.slotly.auth.AuthDtos.RegisterRequest;
import com.oglcnkrty.slotly.auth.AuthDtos.TokenResponse;
import com.oglcnkrty.slotly.auth.AuthDtos.UserResponse;
import com.oglcnkrty.slotly.common.ConflictException;
import com.oglcnkrty.slotly.common.NotFoundException;
import com.oglcnkrty.slotly.common.Tokens;
import com.oglcnkrty.slotly.config.SlotlyProperties;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Short-lived JWT access tokens plus opaque, rotating refresh tokens.
 * Re-using a refresh token that was already rotated revokes every session of that user
 * (a stolen token can be used at most once before the theft is noticed).
 */
@Service
public class AuthService {

	private final UserRepository users;
	private final RefreshTokenRepository refreshTokens;
	private final PasswordEncoder passwordEncoder;
	private final JwtEncoder jwtEncoder;
	private final SlotlyProperties properties;
	private final Clock clock;

	AuthService(UserRepository users, RefreshTokenRepository refreshTokens, PasswordEncoder passwordEncoder,
			JwtEncoder jwtEncoder, SlotlyProperties properties, Clock clock) {
		this.users = users;
		this.refreshTokens = refreshTokens;
		this.passwordEncoder = passwordEncoder;
		this.jwtEncoder = jwtEncoder;
		this.properties = properties;
		this.clock = clock;
	}

	@Transactional
	public TokenResponse register(RegisterRequest request) {
		String email = request.email().trim().toLowerCase();
		if (users.existsByEmailIgnoreCase(email)) {
			throw new ConflictException("An account with this e-mail already exists");
		}
		User user = users.save(new User(email, passwordEncoder.encode(request.password()),
				request.displayName().trim(), clock.instant()));
		return issueTokens(user);
	}

	@Transactional
	public TokenResponse login(LoginRequest request) {
		User user = users.findByEmailIgnoreCase(request.email().trim())
			.filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
			.orElseThrow(() -> new BadCredentialsException("Invalid e-mail or password"));
		return issueTokens(user);
	}

	@Transactional(noRollbackFor = BadCredentialsException.class)
	public TokenResponse refresh(String rawRefreshToken) {
		Instant now = clock.instant();
		RefreshToken token = refreshTokens.findByTokenHash(Tokens.sha256(rawRefreshToken))
			.orElseThrow(() -> new BadCredentialsException("Invalid refresh token"));
		if (token.getRevokedAt() != null) {
			// Reuse of a rotated token: treat as theft and end all sessions.
			refreshTokens.revokeAllForUser(token.getUserId(), now);
			throw new BadCredentialsException("Refresh token was already used");
		}
		if (!token.isUsable(now)) {
			throw new BadCredentialsException("Refresh token expired");
		}
		token.revoke(now);
		User user = users.findById(token.getUserId()).orElseThrow(() -> new NotFoundException("User"));
		return issueTokens(user);
	}

	@Transactional
	public void logout(String rawRefreshToken) {
		refreshTokens.findByTokenHash(Tokens.sha256(rawRefreshToken)).ifPresent(t -> t.revoke(clock.instant()));
	}

	@Transactional(readOnly = true)
	public UserResponse me(long userId) {
		return users.findById(userId).map(UserResponse::of).orElseThrow(() -> new NotFoundException("User"));
	}

	private TokenResponse issueTokens(User user) {
		Instant now = clock.instant();
		var ttl = properties.jwt().accessTokenTtl();
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer("slotly")
			.subject(user.getId().toString())
			.issuedAt(now)
			.expiresAt(now.plus(ttl))
			.claim("email", user.getEmail())
			.build();
		String accessToken = jwtEncoder
			.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();

		String refreshToken = Tokens.random();
		refreshTokens.save(new RefreshToken(user.getId(), Tokens.sha256(refreshToken),
				now.plus(properties.jwt().refreshTokenTtl()), now));

		return new TokenResponse(accessToken, refreshToken, ttl.toSeconds(), UserResponse.of(user));
	}
}
