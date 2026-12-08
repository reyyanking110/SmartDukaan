package com.smartdukaan.pos;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Staging admin requests require BOTH the existing app session/CSRF and verified OIDC MFA.
 * No network discovery, auto-provisioning, email matching, header identity trust or fallback.
 */
@Component
@Profile("staging")
class OidcAdminFilter extends OncePerRequestFilter {
  private final JwtDecoder decoder;
  private final String issuer;
  private final String audience;
  private final String kid;
  private final String acr;
  private final Set<String> amr;
  private final Map<String, UUID> subjects;

  OidcAdminFilter(
      @Value("${app.admin-oidc.issuer}") String issuer,
      @Value("${app.admin-oidc.audience}") String audience,
      @Value("${app.admin-oidc.kid}") String kid,
      @Value("${app.admin-oidc.acr}") String acr,
      @Value("${app.admin-oidc.amr}") String amr,
      @Value("${app.admin-oidc.public-key}") String keyFile,
      @Value("${app.admin-oidc.subject-map}") String mapFile) throws Exception {
    URI uri = URI.create(issuer);
    if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null ||
        uri.getQuery() != null || uri.getFragment() != null ||
        List.of(audience, kid, acr, amr).stream().anyMatch(v -> v.isBlank() || v.contains("<"))) {
      throw new IllegalStateException("Approved OIDC policy required");
    }
    String pem = Files.readString(Path.of(keyFile));
    byte[] der = Base64.getMimeDecoder().decode(pem.replace("-----BEGIN PUBLIC KEY-----", "")
        .replace("-----END PUBLIC KEY-----", ""));
    RSAPublicKey key = (RSAPublicKey) KeyFactory.getInstance("RSA")
        .generatePublic(new X509EncodedKeySpec(der));
    if (key.getModulus().bitLength() < 2048) throw new IllegalStateException("OIDC RSA key too small");
    NimbusJwtDecoder jwt = NimbusJwtDecoder.withPublicKey(key)
        .signatureAlgorithm(SignatureAlgorithm.RS256).build();
    jwt.setClaimSetConverter(OidcAdminFilter::strictClaims);
    jwt.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
    this.decoder = jwt;
    this.issuer = issuer;
    this.audience = audience;
    this.kid = kid;
    this.acr = acr;
    this.amr = Set.copyOf(Arrays.asList(amr.split(",", -1)));
    if (this.amr.stream().anyMatch(String::isBlank) || !this.amr.containsAll(Set.of("mfa", "hwk"))) {
      throw new IllegalStateException("Hardware-backed MFA methods required");
    }
    Map<String, String> mapping = new ObjectMapper().enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION).readValue(Files.readString(Path.of(mapFile)),
        new TypeReference<Map<String, String>>() {});
    Map<String, UUID> identities = new HashMap<>();
    for (var entry : mapping.entrySet()) {
      if (entry.getKey().isBlank() || entry.getKey().contains("<")) throw new IllegalStateException("Invalid OIDC subject");
      identities.put(entry.getKey(), UUID.fromString(entry.getValue()));
    }
    if (identities.isEmpty() || new HashSet<>(identities.values()).size() != identities.size()) {
      throw new IllegalStateException("Nonempty one-to-one OIDC subject mapping required");
    }
    this.subjects = Map.copyOf(identities);
  }

  @Bean
  FilterRegistrationBean<OidcAdminFilter> oidcFilterRegistration() {
    var registration = new FilterRegistrationBean<>(this);
    registration.setEnabled(false); // security-chain ordering only, after SessionFilter
    return registration;
  }

  static Map<String, Object> strictClaims(Map<String, Object> claims) {
    // The default converter synthesizes iat from exp when missing. Enforce raw
    // mandatory claims before conversion, not only on an already-normalized Jwt.
    for (String name : List.of("iat", "exp", "auth_time", "iss", "sub", "aud", "acr", "amr")) {
      if (!claims.containsKey(name) || claims.get(name) == null) throw new IllegalArgumentException("Invalid ID token claims");
    }
    for (String name : List.of("iss", "sub", "acr")) {
      if (!(claims.get(name) instanceof String)) throw new IllegalArgumentException("Invalid ID token claims");
    }
    if (claims.containsKey("azp") && !(claims.get("azp") instanceof String)) throw new IllegalArgumentException("Invalid ID token claims");
    Object aud = claims.get("aud");
    if (!(aud instanceof String) && !(aud instanceof List<?> list && list.stream().allMatch(String.class::isInstance))) {
      throw new IllegalArgumentException("Invalid ID token claims");
    }
    if (!(claims.get("amr") instanceof List<?> methods) || !methods.stream().allMatch(String.class::isInstance)) {
      throw new IllegalArgumentException("Invalid ID token claims");
    }
    return MappedJwtClaimSetConverter.withDefaults(Map.of()).convert(claims);
  }

  static boolean matches(Jwt jwt, Actor actor, Instant now, String issuer, String audience,
      String kid, String acr, Set<String> requiredAmr, Map<String, UUID> subjects) {
    if (actor == null || !"SUPER_ADMIN".equals(actor.role()) || actor.mustChangePassword()) return false;
    if (!"RS256".equals(jwt.getHeaders().get("alg")) || !kid.equals(jwt.getHeaders().get("kid")) ||
        !issuer.equals(jwt.getClaimAsString("iss")) || !List.of(audience).equals(jwt.getAudience()) ||
        (jwt.hasClaim("azp") && !audience.equals(jwt.getClaimAsString("azp"))) ||
        !acr.equals(jwt.getClaimAsString("acr")) ||
        jwt.getSubject() == null || !actor.id().equals(subjects.get(jwt.getSubject()))) return false;
    var methods = jwt.getClaimAsStringList("amr");
    Object authTime = jwt.getClaims().get("auth_time");
    if (methods == null || !methods.containsAll(requiredAmr) ||
        !(authTime instanceof Long || authTime instanceof Integer)) return false;
    Instant authenticated = Instant.ofEpochSecond(((Number) authTime).longValue());
    return jwt.getExpiresAt() != null && jwt.getExpiresAt().isAfter(now) &&
        jwt.getIssuedAt() != null && !jwt.getIssuedAt().isAfter(now.plusSeconds(30)) &&
        !authenticated.isAfter(now.plusSeconds(30)) &&
        !authenticated.isAfter(jwt.getIssuedAt().plusSeconds(30)) &&
        !authenticated.isBefore(now.minusSeconds(300)) &&
        (jwt.getNotBefore() == null || !jwt.getNotBefore().isAfter(now));
  }

  static boolean requiresProof(Actor actor, String path) {
    return actor != null && "SUPER_ADMIN".equals(actor.role()) && !Set.of(
        "/api/v1/auth/login", "/api/v1/auth/me", "/api/v1/auth/logout",
        "/api/v1/auth/password", "/api/v1/health").contains(path);
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
      FilterChain chain) throws ServletException, IOException {
    var authentication = SecurityContextHolder.getContext().getAuthentication();
    Actor actor = authentication != null && authentication.getPrincipal() instanceof Actor a ? a : null;
    // Gate the privileged ACTOR, not a raw URI prefix that servlet decoding may
    // normalize differently (e.g. /api/v1/%61dmin). Existing RBAC rejects other
    // actors on admin endpoints. Only exact normal session-management paths are exempt.
    if (!requiresProof(actor, request.getRequestURI())) {
      chain.doFilter(request, response);
      return;
    }
    try {
      var headers = Collections.list(request.getHeaders("X-SD-OIDC"));
      if (headers.size() != 1 || !headers.getFirst().startsWith("Bearer ") || headers.getFirst().length() > 16384) {
        throw new IllegalArgumentException();
      }
      Jwt token = decoder.decode(headers.getFirst().substring(7));
      if (!matches(token, actor, Instant.now(), issuer, audience, kid, acr, amr, subjects)) {
        throw new IllegalArgumentException();
      }
    } catch (RuntimeException denied) {
      // Never log the token, raw claims, upstream error or session identity.
      response.setStatus(403);
      response.setContentType("application/json");
      response.getWriter().write("{\"message\":\"Matching fresh administrator MFA is required.\"}");
      return;
    }
    chain.doFilter(request, response);
  }
}
