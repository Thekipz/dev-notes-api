package com.devnotes.security;

import org.springframework.security.oauth2.jwt.Jwt;

public record AuthenticatedUser(
        Long userId,
        String username,
        String displayName,
        Long teamId,
        String teamName
) {
    public static AuthenticatedUser fromJwt(Jwt jwt) {
        Number uid = jwt.getClaim("uid");
        Number tid = jwt.getClaim("tid");
        return new AuthenticatedUser(
                uid.longValue(),
                jwt.getSubject(),
                jwt.getClaimAsString("dname"),
                tid.longValue(),
                jwt.getClaimAsString("tname")
        );
    }
}
