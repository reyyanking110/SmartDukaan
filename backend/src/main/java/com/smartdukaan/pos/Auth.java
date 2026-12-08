package com.smartdukaan.pos;

import static org.springframework.http.HttpStatus.*;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.stereotype.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;

@Configuration
class SecurityConfig {

  @Bean
  BCryptPasswordEncoder encoder() {
    return new BCryptPasswordEncoder(12) {
      // SHA-256 prehash avoids BCrypt's 72-byte truncation limit for Unicode passphrases.
      @Override
      protected String encodeNonNullPassword(String raw) {
        return super.encodeNonNullPassword(AuthController.hash(raw));
      }

      @Override
      protected boolean matchesNonNull(String raw, String encoded) {
        return super.matchesNonNull(AuthController.hash(raw), encoded);
      }
    };
  }

  @Bean
  org.springframework.boot.web.servlet.FilterRegistrationBean<SessionFilter> filterRegistration(
    SessionFilter filter
  ) {
    var registration =
      new org.springframework.boot.web.servlet.FilterRegistrationBean<>(filter);
    registration.setEnabled(false);
    return registration;
  }

  @Bean
  SecurityFilterChain security(
    HttpSecurity http,
    SessionFilter filter,
    org.springframework.beans.factory.ObjectProvider<OidcAdminFilter> oidc
  ) throws Exception {
    http.addFilterBefore(filter, UsernamePasswordAuthenticationFilter.class);
    oidc.ifAvailable(f -> http.addFilterAfter(f, SessionFilter.class));
    return http
      .csrf(c -> c.disable())
      .cors(c -> c.disable())
      .sessionManagement(s ->
        s.sessionCreationPolicy(
          org.springframework.security.config.http.SessionCreationPolicy.STATELESS
        )
      )
      .authorizeHttpRequests(a ->
        a
          .requestMatchers(
            "/api/v1/health",
            "/api/v1/auth/login",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html"
          )
          .permitAll()
          .requestMatchers("/api/v1/admin/**")
          .hasRole("SUPER_ADMIN")
          .anyRequest()
          .authenticated()
      )
      .exceptionHandling(e ->
        e
          .authenticationEntryPoint((q, r, x) -> {
            r.setStatus(401);
            r.setContentType("application/json");
            r.getWriter().write(
              "{\"message\":\"Please sign in to continue.\"}"
            );
          })
          .accessDeniedHandler((q, r, x) -> {
            r.setStatus(403);
            r.setContentType("application/json");
            r.getWriter().write(
              "{\"message\":\"You do not have permission for this action.\"}"
            );
          })
      )
      .build();
  }

  record BootstrapCredentials(
    @NotBlank @Email @Size(max = 254) String email,
    @NotBlank @Size(min = 16, max = 200) String password
  ) {
    @Override public String toString() { return "BootstrapCredentials[REDACTED]"; }
  }

  @Bean
  ApplicationRunner bootstrap(
    JdbcTemplate db,
    BCryptPasswordEncoder encoder,
    org.springframework.transaction.PlatformTransactionManager transactions,
    @Value("${app.bootstrap-email}") String email,
    @Value("${app.bootstrap-password}") String password
  ) {
    return args ->
      new org.springframework.transaction.support.TransactionTemplate(
        transactions
      ).executeWithoutResult(transaction -> {
        db.queryForList("select pg_advisory_xact_lock(758135091)");
        if (
          !email.isBlank() &&
          db.queryForObject(
            "select count(*) from users where role='SUPER_ADMIN'",
            Integer.class
          ) == 0
        ) {
          // Match login input bounds and reject malformed bootstrap configuration
          // before inserting an account that its owner could never log into.
          var validator = jakarta.validation.Validation.buildDefaultValidatorFactory();
          try {
            if (!validator.getValidator().validate(new BootstrapCredentials(email.trim(), password)).isEmpty()) {
              throw new IllegalArgumentException("Bootstrap email/password configuration is invalid");
            }
          } finally {
            validator.close();
          }
          db.update(
            "insert into users(id,email,name,password_hash,role,must_change_password) values(?,?,?,?,'SUPER_ADMIN',true)",
            UUID.randomUUID(),
            email.toLowerCase(Locale.ROOT).trim(),
            "Platform administrator",
            encoder.encode(password)
          );
        }
      });
  }
}

record Actor(
  UUID id,
  UUID businessId,
  String email,
  String name,
  String role,
  boolean mustChangePassword,
  String csrf
) {}

@Component
class SessionFilter extends OncePerRequestFilter {

  private final JdbcTemplate db;

  SessionFilter(JdbcTemplate db) {
    this.db = db;
  }

  protected void doFilterInternal(
    HttpServletRequest request,
    HttpServletResponse response,
    FilterChain chain
  ) throws ServletException, IOException {
    if (
      "cross-site".equals(request.getHeader("Sec-Fetch-Site")) &&
      !Set.of("GET", "HEAD", "OPTIONS").contains(request.getMethod())
    ) {
      response.setStatus(403);
      response.setContentType("application/json");
      response
        .getWriter()
        .write("{\"message\":\"Cross-site requests are not allowed.\"}");
      return;
    }
    String token = Arrays.stream(
      Optional.ofNullable(request.getCookies()).orElse(new Cookie[0])
    )
      .filter(c -> c.getName().equals("sd_session"))
      .map(Cookie::getValue)
      .findFirst()
      .orElse(null);
    if (token != null) {
      var actors = db.query(
        "select u.*,s.csrf_token from sessions s join users u on u.id=s.user_id left join businesses b on b.id=u.business_id where s.token_hash=? and s.expires_at>now() and u.active=true and (u.business_id is null or b.status='ACTIVE')",
        (rs, n) ->
          new Actor(
            rs.getObject("id", UUID.class),
            rs.getObject("business_id", UUID.class),
            rs.getString("email"),
            rs.getString("name"),
            rs.getString("role"),
            rs.getBoolean("must_change_password"),
            rs.getString("csrf_token")
          ),
        AuthController.hash(token)
      );
      if (!actors.isEmpty()) {
        Actor actor = actors.getFirst();
        if (
          !Set.of("GET", "HEAD", "OPTIONS").contains(request.getMethod()) &&
          !request.getRequestURI().equals("/api/v1/auth/login") &&
          !actor.csrf().equals(request.getHeader("X-CSRF-Token"))
        ) {
          response.setStatus(403);
          response.setContentType("application/json");
          response
            .getWriter()
            .write(
              "{\"message\":\"Your security token is invalid. Please sign in again.\"}"
            );
          return;
        }
        if (
          actor.mustChangePassword() &&
          !request.getRequestURI().startsWith("/api/v1/auth/")
        ) {
          response.setStatus(403);
          response.setContentType("application/json");
          response
            .getWriter()
            .write("{\"message\":\"Change your temporary password first.\"}");
          return;
        }
        SecurityContextHolder.getContext().setAuthentication(
          new UsernamePasswordAuthenticationToken(
            actor,
            null,
            List.of(new SimpleGrantedAuthority("ROLE_" + actor.role()))
          )
        );
      }
    }
    chain.doFilter(request, response);
  }
}

@RestController
@RequestMapping("/api/v1")
class AuthController {

  final JdbcTemplate db;
  final BCryptPasswordEncoder encoder;
  final boolean secure;
  final String dummy;

  AuthController(
    JdbcTemplate db,
    BCryptPasswordEncoder encoder,
    @Value("${app.secure-cookie}") boolean secure
  ) {
    this.db = db;
    this.encoder = encoder;
    this.secure = secure;
    this.dummy = encoder.encode(random());
  }

  static String random() {
    byte[] b = new byte[32];
    new SecureRandom().nextBytes(b);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
  }

  static String hash(String s) {
    try {
      return HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(
          s.getBytes(StandardCharsets.UTF_8)
        )
      );
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  static Actor actor() {
    return (Actor) SecurityContextHolder.getContext()
      .getAuthentication()
      .getPrincipal();
  }

  record Login(
    @NotBlank @Size(max = 254) String email,
    @NotBlank @Size(max = 200) String password
  ) {}

  record Password(
    @NotBlank @Size(max = 200) String currentPassword,
    @NotBlank @Size(min = 16, max = 200) String newPassword
  ) {}

  @GetMapping("/health")
  Map<String, String> health() {
    db.queryForObject("select 1", Integer.class);
    return Map.of("status", "UP", "service", "Smart Dukaan API");
  }

  @PostMapping("/auth/login")
  Map<String, Object> login(
    @Valid @RequestBody Login input,
    HttpServletResponse response
  ) {
    String email = input.email().trim().toLowerCase(Locale.ROOT),
      key = hash(email);
    int attempts = db.queryForObject(
      "insert into login_attempts(identity_hash,attempts,window_start) values(?,1,now()) on conflict(identity_hash) do update set attempts=case when login_attempts.window_start<now()-interval '15 minutes' then 1 else login_attempts.attempts+1 end, window_start=case when login_attempts.window_start<now()-interval '15 minutes' then now() else login_attempts.window_start end returning attempts",
      Integer.class,
      key
    );
    if (attempts > 10) throw new ResponseStatusException(
      TOO_MANY_REQUESTS,
      "Too many attempts. Try again in 15 minutes."
    );
    var rows = db.queryForList(
      "select u.* from users u left join businesses b on b.id=u.business_id where u.email=? and u.active=true and (u.business_id is null or b.status='ACTIVE')",
      email
    );
    String passwordHash = rows.isEmpty()
      ? dummy
      : (String) rows.getFirst().get("password_hash");
    if (
      !encoder.matches(input.password(), passwordHash) || rows.isEmpty()
    ) throw new ResponseStatusException(
      UNAUTHORIZED,
      "Email or password is incorrect."
    );
    var row = rows.getFirst();
    String token = random(),
      csrf = random();
    db.update(
      "insert into sessions(token_hash,user_id,csrf_token,expires_at) values(?,?,?,?)",
      hash(token),
      row.get("id"),
      csrf,
      java.sql.Timestamp.from(Instant.now().plus(Duration.ofHours(12)))
    );
    db.update("delete from login_attempts where identity_hash=?", key);
    cookie(response, token, 43200);
    return profile(
      new Actor(
        (UUID) row.get("id"),
        (UUID) row.get("business_id"),
        email,
        (String) row.get("name"),
        (String) row.get("role"),
        (Boolean) row.get("must_change_password"),
        csrf
      )
    );
  }

  void cookie(HttpServletResponse response, String token, int age) {
    response.addHeader(
      "Set-Cookie",
      org.springframework.http.ResponseCookie.from("sd_session", token)
        .httpOnly(true)
        .secure(secure)
        .sameSite("Strict")
        .path("/api")
        .maxAge(age)
        .build()
        .toString()
    );
  }

  Map<String, Object> profile(Actor a) {
    var p = new LinkedHashMap<String, Object>();
    p.put("id", a.id());
    p.put("name", a.name());
    p.put("email", a.email());
    p.put("role", a.role());
    p.put("businessId", a.businessId());
    p.put("mustChangePassword", a.mustChangePassword());
    p.put("csrfToken", a.csrf());
    return p;
  }

  @GetMapping("/auth/me")
  Map<String, Object> me() {
    return profile(actor());
  }

  @PostMapping("/auth/logout")
  void logout(HttpServletResponse response) {
    db.update("delete from sessions where user_id=?", actor().id());
    cookie(response, "", 0);
  }

  @PostMapping("/auth/password")
  @org.springframework.transaction.annotation.Transactional
  void password(
    @Valid @RequestBody Password input,
    HttpServletResponse response
  ) {
    Actor a = actor();
    String old = db.queryForObject(
      "select password_hash from users where id=? for update",
      String.class,
      a.id()
    );
    if (
      !encoder.matches(input.currentPassword(), old)
    ) throw new ResponseStatusException(
      BAD_REQUEST,
      "Current password is incorrect."
    );
    if (
      input.currentPassword().equals(input.newPassword())
    ) throw new ResponseStatusException(
      BAD_REQUEST,
      "Choose a different password."
    );
    db.update(
      "update users set password_hash=?,must_change_password=false where id=?",
      encoder.encode(input.newPassword()),
      a.id()
    );
    db.update("delete from sessions where user_id=?", a.id());
    cookie(response, "", 0);
    db.update(
      "insert into audit_logs(id,actor_id,business_id,action) values(?,?,?,'PASSWORD_CHANGED')",
      UUID.randomUUID(),
      a.id(),
      a.businessId()
    );
  }
}
