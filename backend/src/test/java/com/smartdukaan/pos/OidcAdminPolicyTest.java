package com.smartdukaan.pos;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

/** Pure policy fixtures; no keys/signatures generated, Spring context or DB started.
 * Signature verification belongs to NimbusJwtDecoder before this policy executes.
 */
class OidcAdminPolicyTest {
  final Instant now = Instant.parse("2026-12-06T12:00:00Z");
  final UUID id = UUID.fromString("10000000-0000-0000-0000-000000000001");
  final String issuer = "https://idp.example.invalid";
  Actor actor = new Actor(id, null, "unused@example.invalid", "Fixture", "SUPER_ADMIN", false, "unused");

  Map<String, Object> claims() {
    Map<String, Object> c = new HashMap<>();
    c.put("iss", issuer); c.put("sub", "immutable-subject"); c.put("aud", List.of("client"));
    c.put("iat", now.minusSeconds(10)); c.put("exp", now.plusSeconds(120));
    c.put("auth_time", now.minusSeconds(30).getEpochSecond());
    c.put("acr", "required-acr"); c.put("amr", List.of("mfa", "hwk"));
    return c;
  }
  boolean matches(Map<String, Object> c) {
    Jwt token = Jwt.withTokenValue("NONSECRET_UNSIGNED_POLICY_FIXTURE")
        .headers(h -> { h.put("alg", "RS256"); h.put("kid", "approved-kid"); })
        .claims(v -> v.putAll(c)).build();
    return OidcAdminFilter.matches(token, actor, now, issuer, "client", "approved-kid",
        "required-acr", Set.of("mfa", "hwk"), Map.of("immutable-subject", id));
  }
  @Test void rawClaimsCannotSynthesizeMandatoryIatOrCoerceIdentity() {
    for (String missing : List.of("iat", "exp", "auth_time", "iss", "sub", "aud", "acr", "amr")) {
      var raw = claims(); raw.remove(missing);
      assertThatThrownBy(() -> OidcAdminFilter.strictClaims(raw)).isInstanceOf(IllegalArgumentException.class);
    }
    for (String wrongType : List.of("iss", "sub", "acr", "azp", "aud", "amr")) {
      var raw = claims(); raw.put(wrongType, 42L);
      assertThatThrownBy(() -> OidcAdminFilter.strictClaims(raw)).isInstanceOf(IllegalArgumentException.class);
    }
  }
  @Test void encodedPathsCannotSkipPrivilegedActorGate() {
    for (String path : List.of("/api/v1/admin", "/api/v1/%61dmin/users", "/api//v1/admin", "/other")) {
      assertThat(OidcAdminFilter.requiresProof(actor, path)).isTrue();
    }
    assertThat(OidcAdminFilter.requiresProof(actor, "/api/v1/auth/password")).isFalse();
    assertThat(OidcAdminFilter.requiresProof(null, "/api/v1/admin")).isFalse();
  }
  @Test void matchingImmutableIdentityAndFreshMfaRequired() { assertThat(matches(claims())).isTrue(); }
  @Test void wrongClaimsAndMissingAssuranceFailClosed() {
    Map<String, Object> bad = Map.of("iss", "https://evil.invalid", "sub", "unmapped", "aud", List.of("other"),
        "azp", "other", "acr", "weak", "amr", List.of("pwd"),
        "auth_time", now.minusSeconds(301).getEpochSecond());
    bad.forEach((k,v) -> { var c = claims(); c.put(k,v); assertThat(matches(c)).as(k).isFalse(); });
    for (String key : List.of("auth_time", "acr", "amr", "aud", "sub", "exp", "iat")) {
      var c = claims(); c.remove(key); assertThat(matches(c)).as(key).isFalse();
    }
  }
  @Test void expiredFutureAndCrossIdentitySessionsDenied() {
    var c = claims(); c.put("exp", now.minusSeconds(1)); c.put("iat", now.minusSeconds(30));
    assertThat(matches(c)).isFalse();
    c = claims(); c.put("auth_time", now.plusSeconds(31).getEpochSecond()); assertThat(matches(c)).isFalse();
    actor = new Actor(UUID.fromString("20000000-0000-0000-0000-000000000002"), null,
        "unused@example.invalid", "Other", "SUPER_ADMIN", false, "unused");
    assertThat(matches(claims())).isFalse();
    actor = new Actor(id, null, "unused@example.invalid", "Fixture", "OWNER", false, "unused");
    assertThat(matches(claims())).isFalse();
  }
}
