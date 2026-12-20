package org.forafdate.msauth.service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.forafdate.msauth.model.AuthSessionEntity;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SessionService {

    private final AuthSessionRepository authSessionRepository;
    private final SessionTokenGenerator tokenGenerator;
    private final JwtTokenService jwtTokenService;
    private final Duration ttl;

    public SessionService(AuthSessionRepository authSessionRepository,
                          SessionTokenGenerator tokenGenerator,
                          JwtTokenService jwtTokenService,
                          @Value("${auth.session.ttl-minutes}") long ttlMinutes) {
        this.authSessionRepository = authSessionRepository;
        this.tokenGenerator = tokenGenerator;
        this.jwtTokenService = jwtTokenService;
        this.ttl = Duration.ofMinutes(ttlMinutes);
    }

    public IssuedSession issue(UserEntity user) {
        OffsetDateTime createdAt = OffsetDateTime.now();
        OffsetDateTime expiresAt = createdAt.plus(ttl);
        UUID sessionId = UUID.randomUUID();
        String token = jwtTokenService.issue(user, sessionId, createdAt, expiresAt);
        AuthSessionEntity session = new AuthSessionEntity(
                sessionId,
                user,
                tokenGenerator.hash(token),
                createdAt,
                expiresAt
        );
        authSessionRepository.saveAndFlush(session);
        return new IssuedSession(token, session);
    }

    public void revoke(String authorizationHeader) {
        AuthSessionEntity session = requireActiveSession(authorizationHeader);
        session.revoke(OffsetDateTime.now());
        authSessionRepository.saveAndFlush(session);
    }

    @Transactional(readOnly = true)
    public UserEntity requireActiveAccount(String authorizationHeader) {
        AuthSessionEntity session = requireActiveSession(authorizationHeader);
        UserEntity user = session.getUser();
        if (user.getStatus() != AccountStatus.ACTIVE) {
            throw new ApiException(ErrorCode.SESSION_INVALID, null);
        }
        return user;
    }

    @Transactional(readOnly = true)
    public UserEntity requireActiveStaff(String authorizationHeader) {
        UserEntity user = requireActiveAccount(authorizationHeader);
        if (user.getRole() == Role.PATIENT) {
            throw new ApiException(ErrorCode.SESSION_INVALID, null);
        }
        return user;
    }

    @Transactional(readOnly = true)
    public UserEntity requireActivePatient(String authorizationHeader) {
        UserEntity user = requireActiveAccount(authorizationHeader);
        if (user.getRole() != Role.PATIENT) {
            throw new ApiException(ErrorCode.SESSION_INVALID, null);
        }
        return user;
    }

    private AuthSessionEntity requireActiveSession(String authorizationHeader) {
        String token = extractToken(authorizationHeader);
        JwtTokenService.JwtClaims claims = jwtTokenService.decode(token);
        UUID sessionId = parseSessionId(claims.jti());
        AuthSessionEntity session = authSessionRepository.findWithUserById(sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_INVALID, null));
        if (!tokenGenerator.hash(token).equals(session.getTokenHash())) {
            throw new ApiException(ErrorCode.SESSION_INVALID, null);
        }
        if (session.getRevokedAt() != null) {
            throw new ApiException(ErrorCode.SESSION_INVALID, null);
        }
        if (!session.getExpiresAt().isAfter(OffsetDateTime.now())) {
            throw new ApiException(ErrorCode.SESSION_EXPIRED, null);
        }
        return session;
    }

    private UUID parseSessionId(String jti) {
        try {
            return UUID.fromString(jti);
        } catch (RuntimeException exception) {
            throw new ApiException(ErrorCode.SESSION_INVALID, null);
        }
    }

    private String extractToken(String authorizationHeader) {
        if (authorizationHeader == null
                || !authorizationHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new ApiException(ErrorCode.SESSION_REQUIRED, null);
        }
        String token = authorizationHeader.substring(7).trim();
        if (token.isEmpty()) {
            throw new ApiException(ErrorCode.SESSION_REQUIRED, null);
        }
        return token;
    }

    public record IssuedSession(String token, AuthSessionEntity session) {
    }
}
