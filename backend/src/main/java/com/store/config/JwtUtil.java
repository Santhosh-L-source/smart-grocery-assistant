package com.store.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Component
public class JwtUtil {

    @Value("${app.jwt.secret}")
    private String secret;

    @Value("${app.jwt.expiration-ms}")
    private long expirationMs;

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(String employeeId, String name, String role) {
        Map<String, Object> claims = new HashMap<String, Object>();
        claims.put("employeeId", employeeId);
        claims.put("name", name);
        claims.put("role", role);

        return Jwts.builder()
                .claims(claims)
                .subject(employeeId)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expirationMs))
                .signWith(getSigningKey())
                .compact();
    }

    public String generateToken(String employeeId) {
        return generateToken(employeeId, null, null);
    }

    public Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String extractEmployeeId(String token) {
        Claims claims = extractAllClaims(token);
        return claims.getSubject();
    }

    public String extractUsername(String token) {
        return extractEmployeeId(token);
    }

    public String extractName(String token) {
        Claims claims = extractAllClaims(token);
        Object name = claims.get("name");
        if (name != null) {
            return name.toString();
        }
        return null;
    }

    public String extractRole(String token) {
        Claims claims = extractAllClaims(token);
        Object role = claims.get("role");
        if (role != null) {
            return role.toString();
        }
        return null;
    }

    public boolean isTokenExpired(String token) {
        Claims claims = extractAllClaims(token);
        Date expiration = claims.getExpiration();
        return expiration.before(new Date());
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        String employeeId = extractEmployeeId(token);
        if (employeeId == null) {
            return false;
        }
        return employeeId.equals(userDetails.getUsername()) && !isTokenExpired(token);
    }
}
