package org.forafdate.msauth.service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.forafdate.msauth.config.JwtConfig;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.forafdate.msauth.model.UserEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.stereotype.Service;

@Service
public class JwtTokenService {

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final String issuer;
    private final String audience;
    private final String keyId;

    @Autowired
    public JwtTokenService(JwtEncoder encoder,
                           JwtDecoder decoder,
                           JwtConfig jwtConfig) {
        this(encoder, decoder, jwtConfig.issuer(), jwtConfig.audience(), jwtConfig.keyId());
    }

    public JwtTokenService(JwtEncoder encoder,
                           JwtDecoder decoder,
                           String issuer,
                           String audience,
                           String keyId) {
        this.encoder = encoder;
        this.decoder = decoder;
        this.issuer = issuer;
        this.audience = audience;
        this.keyId = keyId;
    }

    public String issue(UserEntity user, UUID sessionId, OffsetDateTime issuedAt, OffsetDateTime expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(audience))
                .subject(user.getId().toString())
                .id(sessionId.toString())
                .issuedAt(issuedAt.toInstant())
                .expiresAt(expiresAt.toInstant())
                .claim("username", user.getUsername())
                .claim("role", user.getRole().name())
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256)
                .keyId(keyId)
                .build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public JwtClaims decode(String token) {
        try {
            Jwt jwt = decoder.decode(token);
            return new JwtClaims(
                    jwt.getId(),
                    jwt.getSubject(),
                    jwt.getClaimAsString("username"),
                    jwt.getClaimAsString("role")
            );
        } catch (JwtValidationException exception) {
            boolean expired = exception.getErrors().stream()
                    .anyMatch(error -> JwtConfig.EXPIRED_ERROR_CODE.equals(error.getErrorCode()));
            throw new ApiException(expired ? ErrorCode.SESSION_EXPIRED : ErrorCode.SESSION_INVALID, null);
        } catch (JwtException exception) {
            throw new ApiException(ErrorCode.SESSION_INVALID, null);
        }
    }

    public record JwtClaims(String jti, String subject, String username, String role) {
    }
}
