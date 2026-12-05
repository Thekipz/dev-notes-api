package com.devnotes.security;

import com.devnotes.exception.InvalidCredentialsException;
import org.springframework.security.oauth2.jwt.Jwt;

public record AuthenticatedUser(
        Long userId,
        String username,
        String displayName,
        Long teamId,
        String teamName
) {
    public static AuthenticatedUser fromJwt(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new InvalidCredentialsException("Invalid authentication token");
        }
        Object uidClaim = jwt.getClaim("uid");
        Object tidClaim = jwt.getClaim("tid");
        if (!(uidClaim instanceof Long || uidClaim instanceof Integer)
                || !(tidClaim instanceof Long || tidClaim instanceof Integer)) {
            throw new InvalidCredentialsException("Invalid authentication token claims");
        }
        long userId = ((Number) uidClaim).longValue();
        long teamId = ((Number) tidClaim).longValue();
        if (userId <= 0 || teamId <= 0) {
            throw new InvalidCredentialsException("Invalid authentication token claims");
        }
        return new AuthenticatedUser(
                userId,
                jwt.getSubject(),
                jwt.getClaimAsString("dname"),
                teamId,
                jwt.getClaimAsString("tname")
        );
    }
}
