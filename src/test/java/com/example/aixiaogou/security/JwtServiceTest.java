package com.example.aixiaogou.security;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class JwtServiceTest {
    private static final String SECRET = "01234567890123456789012345678901";

    @Test
    void createsAndParsesUserIdentity() {
        JwtService service = new JwtService(SECRET, 60_000);
        var user = service.parse(service.createToken(7L, "alice"));
        assertEquals(7L, user.userId());
        assertEquals("alice", user.username());
    }

    @Test
    void rejectsExpiredToken() {
        JwtService service = new JwtService(SECRET, -1);
        assertThrows(RuntimeException.class, () -> service.parse(service.createToken(7L, "alice")));
    }

    @Test
    void rejectsTokenSignedByAnotherSecret() {
        JwtService service = new JwtService(SECRET, 60_000);
        JwtService other = new JwtService("abcdefghijklmnopqrstuvwxyz123456", 60_000);
        assertThrows(RuntimeException.class, () -> service.parse(other.createToken(7L, "alice")));
    }
}
