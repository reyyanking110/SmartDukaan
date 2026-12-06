package com.smartdukaan.pos;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
  properties = {
    "app.bootstrap-email=",
    "app.bootstrap-password=",
    "app.secure-cookie=false",
  }
)
@AutoConfigureMockMvc
class PlatformIntegrationTest {

  static final io.zonky.test.db.postgres.embedded.EmbeddedPostgres postgres =
    startPostgres();

  static io.zonky.test.db.postgres.embedded.EmbeddedPostgres startPostgres() {
    try {
      return io.zonky.test.db.postgres.embedded.EmbeddedPostgres.builder().start();
    } catch (java.io.IOException e) {
      throw new IllegalStateException(e);
    }
  }

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", () ->
      postgres.getJdbcUrl("postgres", "postgres")
    );
    r.add("spring.datasource.username", () -> "postgres");
    r.add("spring.datasource.password", () -> "");
  }

  @Autowired
  MockMvc mvc;

  @Autowired
  JdbcTemplate db;

  @Autowired
  BCryptPasswordEncoder encoder;

  @Autowired
  ObjectMapper json;

  static final String PASSWORD = "test-only-passphrase-2026";

  record Session(Cookie cookie, String csrf) {}

  @BeforeEach
  void reset() {
    db.execute(
      "truncate audit_logs,sessions,login_attempts,subscriptions,users,branches,businesses cascade"
    );
    db.update(
      "insert into users(id,email,name,password_hash,role,must_change_password) values(?,'admin@example.test','Admin',?,'SUPER_ADMIN',false)",
      UUID.randomUUID(),
      encoder.encode(PASSWORD)
    );
  }

  Session login(String email, String password) throws Exception {
    MockHttpServletResponse response = mvc
      .perform(
        post("/api/v1/auth/login")
          .contentType("application/json")
          .content(
            json.writeValueAsString(
              Map.of("email", email, "password", password)
            )
          )
      )
      .andExpect(status().isOk())
      .andReturn()
      .getResponse();
    String raw = response
      .getHeader("Set-Cookie")
      .split(";", 2)[0]
      .substring("sd_session=".length());
    return new Session(
      new Cookie("sd_session", raw),
      json.readTree(response.getContentAsString()).get("csrfToken").asText()
    );
  }

  Map<String, Object> business(String email) {
    return Map.of(
      "name",
      "Shop " + email,
      "ownerName",
      "Owner",
      "email",
      email,
      "contact",
      "03000000000",
      "category",
      "Grocery",
      "branchName",
      "Main",
      "planId",
      "10000000-0000-0000-0000-000000000001",
      "expiresAt",
      Instant.now()
        .plusSeconds(86400 * 30)
        .toString()
    );
  }

  JsonNode createBusiness(Session session, String email) throws Exception {
    return json.readTree(
      mvc
        .perform(
          post("/api/v1/admin/businesses")
            .cookie(session.cookie())
            .header("X-CSRF-Token", session.csrf())
            .contentType("application/json")
            .content(json.writeValueAsString(business(email)))
        )
        .andExpect(status().isCreated())
        .andReturn()
        .getResponse()
        .getContentAsString()
    );
  }

  @Test
  void authenticationAndCsrfAreRequired() throws Exception {
    mvc
      .perform(get("/api/v1/admin/overview"))
      .andExpect(status().isUnauthorized());
    mvc
      .perform(
        post("/api/v1/auth/login")
          .contentType("application/json")
          .content("{\"email\":\"admin@example.test\",\"password\":\"wrong\"}")
      )
      .andExpect(status().isUnauthorized());
    Session admin = login("admin@example.test", PASSWORD);
    mvc
      .perform(
        post("/api/v1/admin/businesses")
          .cookie(admin.cookie())
          .contentType("application/json")
          .content(json.writeValueAsString(business("owner@example.test")))
      )
      .andExpect(status().isForbidden());
  }

  @Test
  void creationIsAtomicAndPasswordsAreHashed() throws Exception {
    Session admin = login("admin@example.test", PASSWORD);
    JsonNode created = createBusiness(admin, "owner@example.test");
    String stored = db.queryForObject(
      "select password_hash from users where email='owner@example.test'",
      String.class
    );
    assertThat(stored).isNotEqualTo(created.get("temporaryPassword").asText());
    assertThat(
      encoder.matches(created.get("temporaryPassword").asText(), stored)
    ).isTrue();
    mvc
      .perform(
        post("/api/v1/admin/businesses")
          .cookie(admin.cookie())
          .header("X-CSRF-Token", admin.csrf())
          .contentType("application/json")
          .content(json.writeValueAsString(business("owner@example.test")))
      )
      .andExpect(status().isConflict());
    assertThat(
      db.queryForObject("select count(*) from businesses", Integer.class)
    ).isEqualTo(1);
    assertThat(
      db.queryForObject(
        "select count(*) from audit_logs where action='BUSINESS_CREATED'",
        Integer.class
      )
    ).isEqualTo(1);
  }

  @Test
  void temporaryPasswordMustChangeAndRevokesSessions() throws Exception {
    Session admin = login("admin@example.test", PASSWORD);
    JsonNode created = createBusiness(admin, "owner@example.test");
    String temporary = created.get("temporaryPassword").asText();
    Session owner = login("owner@example.test", temporary);
    mvc
      .perform(get("/api/v1/businesses/current").cookie(owner.cookie()))
      .andExpect(status().isForbidden());
    mvc
      .perform(
        post("/api/v1/auth/password")
          .cookie(owner.cookie())
          .header("X-CSRF-Token", owner.csrf())
          .contentType("application/json")
          .content(
            json.writeValueAsString(
              Map.of("currentPassword", temporary, "newPassword", PASSWORD)
            )
          )
      )
      .andExpect(status().isOk());
    mvc
      .perform(get("/api/v1/auth/me").cookie(owner.cookie()))
      .andExpect(status().isUnauthorized());
    Session changed = login("owner@example.test", PASSWORD);
    mvc
      .perform(get("/api/v1/businesses/current").cookie(changed.cookie()))
      .andExpect(status().isOk());
  }

  @Test
  void ownerCannotAccessAnotherBusinessOrAdministratorRoutes() throws Exception {
    Session admin = login("admin@example.test", PASSWORD);
    JsonNode a = createBusiness(admin, "a@example.test"),
      b = createBusiness(admin, "b@example.test");
    db.update("update users set must_change_password=false where role='OWNER'");
    Session owner = login(
      "a@example.test",
      a.get("temporaryPassword").asText()
    );
    mvc
      .perform(get("/api/v1/admin/businesses").cookie(owner.cookie()))
      .andExpect(status().isForbidden());
    mvc
      .perform(
        get("/api/v1/businesses/current")
          .param("businessId", b.get("id").asText())
          .cookie(owner.cookie())
      )
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.id").value(a.get("id").asText()));
  }

  @Test
  void suspensionRevokesExistingOwnerSession() throws Exception {
    Session admin = login("admin@example.test", PASSWORD);
    JsonNode b = createBusiness(admin, "owner@example.test");
    db.update("update users set must_change_password=false where role='OWNER'");
    Session owner = login(
      "owner@example.test",
      b.get("temporaryPassword").asText()
    );
    mvc
      .perform(
        patch("/api/v1/admin/businesses/" + b.get("id").asText() + "/status")
          .cookie(admin.cookie())
          .header("X-CSRF-Token", admin.csrf())
          .contentType("application/json")
          .content("{\"status\":\"SUSPENDED\"}")
      )
      .andExpect(status().isOk());
    mvc
      .perform(get("/api/v1/businesses/current").cookie(owner.cookie()))
      .andExpect(status().isUnauthorized());
  }

  @Test
  void subscriptionChangesPersistAndAreAudited() throws Exception {
    Session admin = login("admin@example.test", PASSWORD);
    JsonNode b = createBusiness(admin, "owner@example.test");
    mvc
      .perform(
        put(
          "/api/v1/admin/businesses/" + b.get("id").asText() + "/subscription"
        )
          .cookie(admin.cookie())
          .header("X-CSRF-Token", admin.csrf())
          .contentType("application/json")
          .content(
            json.writeValueAsString(
              Map.of(
                "planId",
                "10000000-0000-0000-0000-000000000002",
                "expiresAt",
                Instant.now()
                  .plusSeconds(86400 * 90)
                  .toString()
              )
            )
          )
      )
      .andExpect(status().isOk());
    assertThat(
      db.queryForObject(
        "select p.name from subscriptions s join subscription_plans p on p.id=s.plan_id where s.business_id=?",
        String.class,
        UUID.fromString(b.get("id").asText())
      )
    ).isEqualTo("Business");
    assertThat(
      db.queryForObject(
        "select count(*) from audit_logs where action='SUBSCRIPTION_UPDATED'",
        Integer.class
      )
    ).isEqualTo(1);
  }

  @Test
  void repeatedFailedLoginsAreRateLimited() throws Exception {
    String body = json.writeValueAsString(
      Map.of("email", "missing@example.test", "password", "wrong")
    );
    for (int i = 0; i < 10; i++) mvc
      .perform(
        post("/api/v1/auth/login").contentType("application/json").content(body)
      )
      .andExpect(status().isUnauthorized());
    mvc
      .perform(
        post("/api/v1/auth/login").contentType("application/json").content(body)
      )
      .andExpect(status().isTooManyRequests());
  }
}
