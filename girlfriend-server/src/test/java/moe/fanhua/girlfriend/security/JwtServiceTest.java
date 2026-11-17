package moe.fanhua.girlfriend.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    @Test
    void issuesAndVerifiesToken() {
        JwtService service = new JwtService("test-secret", 3600);
        String token = service.issue("admin");

        assertThat(token.split("\\.")).hasSize(3);
        assertThat(service.verify(token)).contains("admin");
    }

    @Test
    void rejectsTamperedToken() {
        JwtService service = new JwtService("test-secret", 3600);
        String token = service.issue("admin");
        String tampered = token.substring(0, token.length() - 3) + "abc";

        assertThat(service.verify(tampered)).isEmpty();
    }

    @Test
    void rejectsTokenSignedWithAnotherSecret() {
        JwtService issuer = new JwtService("secret-a", 3600);
        JwtService verifier = new JwtService("secret-b", 3600);

        assertThat(verifier.verify(issuer.issue("admin"))).isEmpty();
    }

    @Test
    void rejectsExpiredToken() {
        JwtService service = new JwtService("test-secret", -10);
        assertThat(service.verify(service.issue("admin"))).isEmpty();
    }

    @Test
    void rejectsGarbage() {
        JwtService service = new JwtService("test-secret", 3600);
        assertThat(service.verify(null)).isEmpty();
        assertThat(service.verify("")).isEmpty();
        assertThat(service.verify("not-a-token")).isEmpty();
    }
}
