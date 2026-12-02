package mtogo.security;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import mtogo.exceptions.UnauthorizedException;
import mtogo.feature.role.domain.RoleName;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService
{
    private static final String ACCESS_ISSUER = "mtogo";
    private static final String ROLE_SELECTION_ISSUER = "mtogo-role-selection";
    private static final long ROLE_SELECTION_LIFETIME_SECONDS = 120;
    private final SecretKey key;
    private final long lifetimeSeconds;

    public JwtService(@Value("${app.jwt.secret:}") String secret,
            @Value("${app.jwt.lifetime-seconds:900}") long lifetimeSeconds)
    {
        if (lifetimeSeconds < 1 || lifetimeSeconds > 86400)
        {
            throw new IllegalArgumentException("JWT lifetime must be between 1 and 86400 seconds");
        }
        if (secret.isBlank())
        {
            throw new IllegalArgumentException("JWT_SECRET must contain a Base64 signing key");
        }
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        this.lifetimeSeconds = lifetimeSeconds;
    }

    public IssuedToken issue(Long userId, long sessionVersion, RoleName role)
    {
        return issue(ACCESS_ISSUER, userId, sessionVersion, lifetimeSeconds, role.name());
    }

    public String issueRoleSelection(Long userId, long sessionVersion)
    {
        return issue(ROLE_SELECTION_ISSUER, userId, sessionVersion, ROLE_SELECTION_LIFETIME_SECONDS, null).value();
    }

    private IssuedToken issue(String issuer, Long userId, long sessionVersion, long duration, String role)
    {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(duration);
        var builder = Jwts.builder().issuer(issuer).subject(userId.toString()).issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt)).claim("sessionVersion", sessionVersion)
                .id(UUID.randomUUID().toString());
        if (role != null)
        {
            builder.claim("role", role);
        }
        String token = builder.signWith(key).compact();
        return new IssuedToken(token, expiresAt);
    }

    public VerifiedToken verify(String token)
    {
        return verify(token, ACCESS_ISSUER);
    }

    public VerifiedToken verifyRoleSelection(String token)
    {
        return verify(token, ROLE_SELECTION_ISSUER);
    }

    private VerifiedToken verify(String token, String issuer)
    {
        try
        {
            Claims claims = Jwts.parser().verifyWith(key).requireIssuer(issuer).build().parseSignedClaims(token)
                    .getPayload();
            Number sessionVersion = claims.get("sessionVersion", Number.class);
            boolean isAccessToken = ACCESS_ISSUER.equals(issuer);
            String role = claims.get("role", String.class);
            if (claims.getExpiration() == null || sessionVersion == null || (isAccessToken && role == null))
            {
                throw new IllegalArgumentException("Missing token claims");
            }
            return new VerifiedToken(Long.valueOf(claims.getSubject()), sessionVersion.longValue(),
                    isAccessToken ? RoleName.valueOf(role) : null);
        } catch (JwtException | IllegalArgumentException exception)
        {
            throw new UnauthorizedException("Invalid or expired token", exception);
        }
    }

    public record IssuedToken(String value, Instant expiresAt)
    {
    }
    public record VerifiedToken(Long userId, long sessionVersion, RoleName role)
    {
    }
}
