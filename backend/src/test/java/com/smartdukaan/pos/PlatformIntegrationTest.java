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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
  webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
  properties = {
    "app.bootstrap-email=",
    "app.bootstrap-password=",
    "app.secure-cookie=false",
    "app.credential-recovery-enabled=true",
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

  @org.springframework.boot.test.web.server.LocalServerPort
  int httpPort;

  @Autowired
  org.springframework.transaction.PlatformTransactionManager transactions;

  @Autowired
  MockMvc mvc;

  @Autowired
  JdbcTemplate db;

  @Autowired
  BCryptPasswordEncoder encoder;

  @Autowired
  ObjectMapper json;

  @Test
  void bootUpgradeRetainsJackson2AndRestOnlyApiSurface() {
    var adapters = mvc.getDispatcherServlet().getWebApplicationContext()
      .getBean(org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter.class);
    var jsonConverters = adapters.getMessageConverters().stream()
      .filter(c -> c instanceof org.springframework.http.converter.json.MappingJackson2HttpMessageConverter)
      .toList();
    assertThat(jsonConverters).hasSize(1);
    assertThat(((org.springframework.http.converter.json.MappingJackson2HttpMessageConverter) jsonConverters.getFirst())
      .getObjectMapper()).isSameAs(json);
    var mappings = mvc.getDispatcherServlet().getWebApplicationContext()
      .getBean(org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping.class);
    var handlers = mappings.getHandlerMethods().values().stream()
      .filter(h -> h.getBeanType().getPackageName().equals("com.smartdukaan.pos")).toList();
    assertThat(handlers).isNotEmpty();
    for (var handler : handlers) {
      assertThat(org.springframework.core.annotation.AnnotatedElementUtils.hasAnnotation(
        handler.getBeanType(), org.springframework.web.bind.annotation.RestController.class)).isTrue();
      assertThat(handler.getMethod().getGenericReturnType().getTypeName())
        .doesNotContain("SseEmitter", "ModelAndView", "FragmentsRendering", "ResponseBodyEmitter");
    }
  }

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

  record Shop(Session session, UUID business, UUID branch, UUID device) {}

  Shop shop(String email) throws Exception {
    Session admin = login("admin@example.test", PASSWORD);
    JsonNode b = createBusiness(admin, email);
    UUID business = UUID.fromString(b.get("id").asText());
    db.update(
      "update users set must_change_password=false where business_id=?",
      business
    );
    Session owner = login(email, b.get("temporaryPassword").asText());
    UUID branch = db.queryForObject(
        "select id from branches where business_id=?",
        UUID.class,
        business
      ),
      device = UUID.randomUUID();
    send(
      "POST",
      "/devices",
      owner,
      Map.of("id", device, "name", "Integration test"),
      null
    ).andExpect(status().isOk());
    return new Shop(owner, business, branch, device);
  }

  org.springframework.test.web.servlet.ResultActions send(
    String method,
    String path,
    Session session,
    Object data,
    UUID key
  ) throws Exception {
    var request =
      org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(
        org.springframework.http.HttpMethod.valueOf(method),
        "/api/v1" + path
      )
        .cookie(session.cookie())
        .header("X-CSRF-Token", session.csrf());
    if (data != null) request
      .contentType("application/json")
      .content(json.writeValueAsString(data));
    if (key != null) request.header("Idempotency-Key", key.toString());
    return mvc.perform(request);
  }

  UUID product(Shop shop) throws Exception {
    var input = new LinkedHashMap<String, Object>();
    input.put("name", "Test rice");
    input.put("sku", UUID.randomUUID().toString());
    input.put("barcode", "1234567890123");
    input.put("unit", "kg");
    input.put("sellingPrice", 100);
    input.put("purchasePrice", 60);
    input.put("taxRate", 10);
    input.put("minimumStock", 2);
    input.put("attributes", Map.of("batch", "test"));
    input.put("version", 1);
    return UUID.fromString(
      json
        .readTree(
          send("POST", "/products", shop.session(), input, null)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString()
        )
        .get("id")
        .asText()
    );
  }

  void opening(Shop shop, UUID product, String quantity) throws Exception {
    send(
      "POST",
      "/inventory/adjustments",
      shop.session(),
      Map.of(
        "branchId",
        shop.branch(),
        "productId",
        product,
        "quantity",
        quantity,
        "unitCost",
        60,
        "reason",
        "Opening stock"
      ),
      UUID.randomUUID()
    ).andExpect(status().isOk());
  }

  Map<String, Object> sale(Shop shop, UUID product, String quantity) {
    return Map.of(
      "branchId",
      shop.branch(),
      "deviceId",
      shop.device(),
      "occurredAt",
      Instant.now().minusSeconds(1).toString(),
      "items",
      List.of(
        Map.of(
          "productId",
          product,
          "quantity",
          quantity,
          "discount",
          "0.00",
          "expectedPrice",
          "100.00",
          "expectedTaxRate",
          "10"
        )
      ),
      "payments",
      List.of(
        Map.of(
          "method",
          "CASH",
          "amount",
          new java.math.BigDecimal(quantity)
            .multiply(new java.math.BigDecimal("110"))
            .toString()
        )
      )
    );
  }

  @Test
  void checkoutIsServerPricedAtomicAndIdempotent() throws Exception {
    Shop shop = shop("retail@example.test");
    UUID p = product(shop);
    opening(shop, p, "10");
    UUID key = UUID.randomUUID();
    var request = sale(shop, p, "2");
    send("POST", "/sales", shop.session(), request, key)
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.total").value(220));
    send("POST", "/sync/sales", shop.session(), request, key).andExpect(
      status().isOk()
    );
    assertThat(
      db.queryForObject("select count(*) from sales", Integer.class)
    ).isEqualTo(1);
    assertThat(
      db.queryForObject(
        "select quantity from inventory where product_id=?",
        java.math.BigDecimal.class,
        p
      )
    ).isEqualByComparingTo("8");
    assertThat(
      db.queryForObject(
        "select cogs from sales where id=?",
        java.math.BigDecimal.class,
        key
      )
    ).isEqualByComparingTo("120");
    assertThat(
      db.queryForObject(
        "select sum(amount) from cash_movements",
        java.math.BigDecimal.class
      )
    ).isEqualByComparingTo("220");
    send("POST", "/sales", shop.session(), sale(shop, p, "1"), key).andExpect(
      status().isConflict()
    );
  }

  @Test
  void staleOfflinePricesAndOversellingCreateNoFinancialRecords() throws Exception {
    Shop shop = shop("offline@example.test");
    UUID p = product(shop);
    opening(shop, p, "1");
    UUID key = UUID.randomUUID();
    var request = sale(shop, p, "1");
    db.update("update products set selling_price=101 where id=?", p);
    send("POST", "/sync/sales", shop.session(), request, key).andExpect(
      status().isConflict()
    );
    assertThat(
      db.queryForObject("select count(*) from sales", Integer.class)
    ).isZero();
    db.update("update products set selling_price=100 where id=?", p);
    send("POST", "/sync/sales", shop.session(), request, key).andExpect(
      status().isOk()
    );
    send(
      "POST",
      "/sales",
      shop.session(),
      sale(shop, p, "1"),
      UUID.randomUUID()
    ).andExpect(status().isConflict());
    assertThat(
      db.queryForObject("select count(*) from sales", Integer.class)
    ).isEqualTo(1);
  }

  @Test
  void concurrentDevicesCannotSellTheSameFinalUnit() throws Exception {
    Shop shop = shop("concurrent@example.test");
    UUID p = product(shop);
    opening(shop, p, "1");
    var request = sale(shop, p, "1");
    try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var futures = executor.invokeAll(
        List.<java.util.concurrent.Callable<Integer>>of(
          () ->
            send("POST", "/sales", shop.session(), request, UUID.randomUUID())
              .andReturn()
              .getResponse()
              .getStatus(),
          () ->
            send("POST", "/sales", shop.session(), request, UUID.randomUUID())
              .andReturn()
              .getResponse()
              .getStatus()
        )
      );
      var codes = List.of(futures.get(0).get(), futures.get(1).get());
      assertThat(codes).containsExactlyInAnyOrder(200, 409);
    }
    assertThat(
      db.queryForObject(
        "select quantity from inventory where product_id=?",
        java.math.BigDecimal.class,
        p
      )
    ).isEqualByComparingTo("0");
  }

  @Test
  void purchasesAndPaymentsProduceTraceableSupplierDebt() throws Exception {
    Shop shop = shop("purchase@example.test");
    UUID p = product(shop);
    opening(shop, p, "2");
    UUID supplier = UUID.randomUUID();
    db.update(
      "insert into suppliers(id,business_id,name) values(?,?,'Supplier')",
      supplier,
      shop.business()
    );
    UUID key = UUID.randomUUID();
    send(
      "POST",
      "/purchases",
      shop.session(),
      Map.of(
        "branchId",
        shop.branch(),
        "supplierId",
        supplier,
        "invoiceNumber",
        "INV-1",
        "items",
        List.of(Map.of("productId", p, "quantity", "2", "unitCost", "80")),
        "paid",
        "60",
        "method",
        "CASH"
      ),
      key
    ).andExpect(status().isOk());
    assertThat(
      db.queryForObject(
        "select average_cost from inventory where product_id=?",
        java.math.BigDecimal.class,
        p
      )
    ).isEqualByComparingTo("70");
    assertThat(
      db.queryForObject(
        "select sum(amount) from supplier_ledger",
        java.math.BigDecimal.class
      )
    ).isEqualByComparingTo("100");
    send(
      "POST",
      "/suppliers/" + supplier + "/payments",
      shop.session(),
      Map.of("branchId", shop.branch(), "amount", "40", "method", "CASH"),
      UUID.randomUUID()
    ).andExpect(status().isOk());
    assertThat(
      db.queryForObject(
        "select sum(amount) from supplier_ledger",
        java.math.BigDecimal.class
      )
    ).isEqualByComparingTo("60");
  }

  @Test
  void creditSaleIsNotCashAndReturnPreservesOriginalSale() throws Exception {
    Shop shop = shop("credit@example.test");
    UUID p = product(shop);
    opening(shop, p, "3");
    UUID customer = UUID.randomUUID();
    db.update(
      "insert into customers(id,business_id,name,credit_limit) values(?,?,'Customer',1000)",
      customer,
      shop.business()
    );
    var request = new LinkedHashMap<String, Object>(sale(shop, p, "2"));
    request.put("customerId", customer);
    request.put("payments", List.of(Map.of("method", "CASH", "amount", "20")));
    UUID sale = UUID.randomUUID();
    send("POST", "/sales", shop.session(), request, sale).andExpect(
      status().isOk()
    );
    assertThat(
      db.queryForObject(
        "select sum(amount) from customer_ledger",
        java.math.BigDecimal.class
      )
    ).isEqualByComparingTo("200");
    assertThat(
      db.queryForObject(
        "select sum(amount) from cash_movements",
        java.math.BigDecimal.class
      )
    ).isEqualByComparingTo("20");
    UUID item = db.queryForObject(
      "select id from sale_items where sale_id=?",
      UUID.class,
      sale
    );
    var returned = Map.of(
      "saleId",
      sale,
      "reason",
      "Changed mind",
      "method",
      "CASH",
      "items",
      List.of(Map.of("saleItemId", item, "quantity", "2", "restock", true))
    );
    send("POST", "/returns", shop.session(), returned, UUID.randomUUID())
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.refund").value(20));
    assertThat(
      db.queryForObject(
        "select total from sales where id=?",
        java.math.BigDecimal.class,
        sale
      )
    ).isEqualByComparingTo("220");
    assertThat(
      db.queryForObject(
        "select sum(amount) from customer_ledger",
        java.math.BigDecimal.class
      )
    ).isEqualByComparingTo("0");
    assertThat(
      db.queryForObject(
        "select quantity from inventory where product_id=?",
        java.math.BigDecimal.class,
        p
      )
    ).isEqualByComparingTo("3");
    send(
      "POST",
      "/returns",
      shop.session(),
      returned,
      UUID.randomUUID()
    ).andExpect(status().isConflict());
  }

  @Test
  void tenantAndEmployeePermissionsApplyOnServer() throws Exception {
    Shop a = shop("isolation-a@example.test"),
      b = shop("isolation-b@example.test");
    UUID p = product(b);
    opening(b, p, "2");
    send(
      "POST",
      "/sales",
      a.session(),
      sale(a, p, "1"),
      UUID.randomUUID()
    ).andExpect(status().isConflict());
    UUID employee = UUID.randomUUID();
    db.update(
      "insert into users(id,business_id,branch_id,name,email,password_hash,role,must_change_password) values(?,?,?,'Cashier','cashier@example.test',?,'CASHIER',false)",
      employee,
      a.business(),
      a.branch(),
      encoder.encode(PASSWORD)
    );
    Session cashier = login("cashier@example.test", PASSWORD);
    send(
      "POST",
      "/customers",
      cashier,
      Map.of("name", "Unapproved credit", "phone", "", "creditLimit", "100000"),
      null
    ).andExpect(status().isForbidden());
    send(
      "POST",
      "/customers",
      cashier,
      Map.of("name", "Cash customer", "phone", "", "creditLimit", "0"),
      null
    ).andExpect(status().isCreated());
    send(
      "POST",
      "/inventory/adjustments",
      cashier,
      Map.of(
        "branchId",
        a.branch(),
        "productId",
        p,
        "quantity",
        "1",
        "unitCost",
        "1",
        "reason",
        "Forbidden"
      ),
      UUID.randomUUID()
    ).andExpect(status().isForbidden());
    send(
      "GET",
      "/reports/summary?branchId=" +
        a.branch() +
        "&from=2026-01-01&to=2026-12-31",
      cashier,
      null,
      null
    ).andExpect(status().isForbidden());
    send(
      "GET",
      "/products?branchId=" + b.branch(),
      cashier,
      null,
      null
    ).andExpect(status().isNotFound());
  }

  @Test
  void returnAfterCustomerPaymentRefundsCollectedMoneyWithoutNegativeDebt() throws Exception {
    Shop shop = shop("paid-credit@example.test");
    UUID p = product(shop);
    opening(shop, p, "2");
    UUID customer = UUID.randomUUID();
    db.update(
      "insert into customers(id,business_id,name,credit_limit) values(?,?,'Customer',1000)",
      customer,
      shop.business()
    );
    var request = new LinkedHashMap<String, Object>(sale(shop, p, "1"));
    request.put("customerId", customer);
    request.put("payments", List.of());
    UUID sale = UUID.randomUUID();
    send("POST", "/sales", shop.session(), request, sale).andExpect(
      status().isOk()
    );
    send(
      "POST",
      "/customers/" + customer + "/payments",
      shop.session(),
      Map.of("branchId", shop.branch(), "amount", "110", "method", "CASH"),
      UUID.randomUUID()
    ).andExpect(status().isOk());
    UUID item = db.queryForObject(
      "select id from sale_items where sale_id=?",
      UUID.class,
      sale
    );
    send(
      "POST",
      "/returns",
      shop.session(),
      Map.of(
        "saleId",
        sale,
        "reason",
        "Return after payment",
        "method",
        "CASH",
        "items",
        List.of(Map.of("saleItemId", item, "quantity", "1", "restock", true))
      ),
      UUID.randomUUID()
    )
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.refund").value(110))
      .andExpect(jsonPath("$.creditReversed").value(0));
    assertThat(
      db.queryForObject(
        "select sum(amount) from customer_ledger where customer_id=?",
        java.math.BigDecimal.class,
        customer
      )
    ).isEqualByComparingTo("0");
    assertThat(
      db.queryForObject(
        "select sum(amount) from cash_movements where business_id=?",
        java.math.BigDecimal.class,
        shop.business()
      )
    ).isEqualByComparingTo("0");
  }

  @Test
  void anotherActorCannotReplayACommittedReturn() throws Exception {
    Shop shop = shop("replay@example.test");
    UUID p = product(shop);
    opening(shop, p, "2");
    UUID sale = UUID.randomUUID();
    send("POST", "/sales", shop.session(), sale(shop, p, "1"), sale).andExpect(
      status().isOk()
    );
    UUID item = db.queryForObject(
      "select id from sale_items where sale_id=?",
      UUID.class,
      sale
    );
    var input = Map.of(
      "saleId",
      sale,
      "reason",
      "Replay check",
      "method",
      "CASH",
      "items",
      List.of(Map.of("saleItemId", item, "quantity", "1", "restock", true))
    );
    UUID key = UUID.randomUUID();
    send("POST", "/returns", shop.session(), input, key).andExpect(
      status().isOk()
    );
    db.update(
      "insert into users(id,business_id,branch_id,name,email,password_hash,role,must_change_password) values(?,?,?,'Manager','replay-manager@example.test',?,'MANAGER',false)",
      UUID.randomUUID(),
      shop.business(),
      shop.branch(),
      encoder.encode(PASSWORD)
    );
    Session manager = login("replay-manager@example.test", PASSWORD);
    // An unrelated audit event with an attacker-chosen matching UUID must not
    // establish ownership of the original financial transaction.
    send(
      "POST",
      "/devices",
      manager,
      Map.of("id", key, "name", "Unrelated reference"),
      null
    ).andExpect(status().isOk());
    send("POST", "/returns", manager, input, key).andExpect(
      status().isForbidden()
    );
    send("POST", "/returns", shop.session(), input, key).andExpect(
      status().isOk()
    );
  }

  @Test
  void barcodeTransferBankSplitExpenseAndExpiryAreEnforced() throws Exception {
    Shop shop = shop("audit-workflow@example.test");
    UUID p = product(shop);
    opening(shop, p, "5");
    send(
      "GET",
      "/barcodes/1234567890123?branchId=" + shop.branch(),
      shop.session(),
      null,
      null
    )
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.id").value(p.toString()));
    UUID target = UUID.randomUUID();
    db.update(
      "insert into branches(id,business_id,name) values(?,?,'Second')",
      target,
      shop.business()
    );
    UUID transfer = UUID.randomUUID();
    var move = Map.of(
      "sourceBranchId",
      shop.branch(),
      "targetBranchId",
      target,
      "productId",
      p,
      "quantity",
      "2"
    );
    send("POST", "/stock-transfers", shop.session(), move, transfer).andExpect(
      status().isOk()
    );
    send("POST", "/stock-transfers", shop.session(), move, transfer).andExpect(
      status().isOk()
    );
    assertThat(
      db.queryForObject(
        "select quantity from inventory where branch_id=? and product_id=?",
        java.math.BigDecimal.class,
        target,
        p
      )
    ).isEqualByComparingTo("2");
    var request = new LinkedHashMap<String, Object>(sale(shop, p, "1"));
    request.put(
      "payments",
      List.of(
        Map.of("method", "CASH", "amount", "10"),
        Map.of("method", "BANK", "amount", "100")
      )
    );
    send(
      "POST",
      "/sales",
      shop.session(),
      request,
      UUID.randomUUID()
    ).andExpect(status().isOk());
    send(
      "POST",
      "/expenses",
      shop.session(),
      Map.of(
        "branchId",
        shop.branch(),
        "category",
        "Utilities",
        "note",
        "Audit test",
        "amount",
        "5",
        "method",
        "CASH",
        "expenseDate",
        java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString()
      ),
      UUID.randomUUID()
    ).andExpect(status().isOk());
    String today = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();
    send(
      "GET",
      "/reports/summary?branchId=" +
        shop.branch() +
        "&from=" +
        today +
        "&to=" +
        today,
      shop.session(),
      null,
      null
    )
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.net_sales").value(100))
      .andExpect(jsonPath("$.gross_profit").value(40))
      .andExpect(jsonPath("$.net_operating_result").value(35))
      .andExpect(jsonPath("$.cash_in_hand").value(5));
    db.update(
      "update subscriptions set expires_at=now()-interval '1 day' where business_id=?",
      shop.business()
    );
    send(
      "GET",
      "/products?branchId=" + shop.branch(),
      shop.session(),
      null,
      null
    ).andExpect(status().isForbidden());
    send(
      "POST",
      "/sales",
      shop.session(),
      request,
      UUID.randomUUID()
    ).andExpect(status().isForbidden());
  }

  @Test
  void bankPurchaseRetainsPaymentMethodWithoutInventingCash() throws Exception {
    Shop shop = shop("bank-purchase@example.test");
    UUID p = product(shop),
      supplier = UUID.randomUUID(),
      key = UUID.randomUUID();
    db.update(
      "insert into suppliers(id,business_id,name) values(?,?,'Bank supplier')",
      supplier,
      shop.business()
    );
    send(
      "POST",
      "/purchases",
      shop.session(),
      Map.of(
        "branchId",
        shop.branch(),
        "supplierId",
        supplier,
        "invoiceNumber",
        "BANK-1",
        "items",
        List.of(Map.of("productId", p, "quantity", "2", "unitCost", "60")),
        "paid",
        "120",
        "method",
        "BANK"
      ),
      key
    ).andExpect(status().isOk());
    assertThat(
      db.queryForObject(
        "select method from purchases where id=?",
        String.class,
        key
      )
    ).isEqualTo("BANK");
    assertThat(
      db.queryForObject(
        "select count(*) from cash_movements where business_id=?",
        Integer.class,
        shop.business()
      )
    ).isZero();
  }

  @Test
  void bootstrapCreatesUsableAdminRequiresChangeAndNeverReplacesExistingAdmin() throws Exception {
    db.execute("truncate audit_logs,sessions,login_attempts,subscriptions,users,branches,businesses cascade");
    var config = new SecurityConfig();
    config.bootstrap(db, encoder, transactions, "setup@example.test", PASSWORD).run(null);
    String stored = db.queryForObject("select password_hash from users where email='setup@example.test'", String.class);
    assertThat(encoder.matches(PASSWORD, stored)).isTrue();
    assertThat(stored).isNotEqualTo(PASSWORD);
    Session initial = login("setup@example.test", PASSWORD);
    mvc.perform(get("/api/v1/admin/overview").cookie(initial.cookie())).andExpect(status().isForbidden());
    String replacement = "replacement-test-only-passphrase-2026";
    mvc.perform(post("/api/v1/auth/password").cookie(initial.cookie())
      .header("X-CSRF-Token", initial.csrf()).contentType("application/json")
      .content(json.writeValueAsString(Map.of("currentPassword", PASSWORD, "newPassword", replacement))))
      .andExpect(status().isOk());
    mvc.perform(get("/api/v1/auth/me").cookie(initial.cookie())).andExpect(status().isUnauthorized());
    Session changed = login("setup@example.test", replacement);
    mvc.perform(get("/api/v1/admin/overview").cookie(changed.cookie())).andExpect(status().isOk());
    config.bootstrap(db, encoder, transactions, "another@example.test", PASSWORD).run(null);
    assertThat(db.queryForObject("select count(*) from users where role='SUPER_ADMIN'", Integer.class)).isEqualTo(1);
    assertThat(encoder.matches(replacement, db.queryForObject("select password_hash from users where email='setup@example.test'", String.class))).isTrue();
  }

  @Test
  void bootstrapNeverReactivatesOrReplacesInactiveAdmin() throws Exception {
    String original = db.queryForObject("select password_hash from users where email='admin@example.test'", String.class);
    db.update("update users set active=false where role='SUPER_ADMIN'");
    new SecurityConfig().bootstrap(db, encoder, transactions, "replacement@example.test", PASSWORD).run(null);
    assertThat(db.queryForObject("select count(*) from users where role='SUPER_ADMIN'", Integer.class)).isEqualTo(1);
    assertThat(db.queryForObject("select password_hash from users where email='admin@example.test'", String.class)).isEqualTo(original);
    assertThat(db.queryForObject("select active from users where email='admin@example.test'", Boolean.class)).isFalse();
    assertThat(new SecurityConfig.BootstrapCredentials("private@example.test", PASSWORD).toString())
      .doesNotContain(PASSWORD, "private@example.test");
  }

  @Test
  void bootstrapIsDisabledWithoutEmailAndRejectsUnusableCredentials() throws Exception {
    db.execute("truncate audit_logs,sessions,login_attempts,subscriptions,users,branches,businesses cascade");
    var config = new SecurityConfig();
    config.bootstrap(db, encoder, transactions, "", "").run(null);
    for (String[] input : List.of(new String[]{"bad-email", PASSWORD},
        new String[]{"setup@example.test", "short"}, new String[]{"setup@example.test", "x".repeat(201)})) {
      assertThatThrownBy(() -> config.bootstrap(db, encoder, transactions, input[0], input[1]).run(null))
        .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining(input[1]);
    }
    assertThat(db.queryForObject("select count(*) from users", Integer.class)).isZero();
  }

  @Test
  void concurrentBootstrapCreatesOnlyOneAdministrator() throws Exception {
    db.execute(
      "truncate audit_logs,sessions,login_attempts,subscriptions,users,branches,businesses cascade"
    );
    var config = new SecurityConfig();
    var first = config.bootstrap(
      db,
      encoder,
      transactions,
      "bootstrap-a@example.test",
      PASSWORD
    );
    var second = config.bootstrap(
      db,
      encoder,
      transactions,
      "bootstrap-b@example.test",
      PASSWORD
    );
    try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      for (var result : executor.invokeAll(
        List.<java.util.concurrent.Callable<Void>>of(
          () -> {
            first.run(null);
            return null;
          },
          () -> {
            second.run(null);
            return null;
          }
        )
      ))
        result.get();
    }
    assertThat(
      db.queryForObject(
        "select count(*) from users where role='SUPER_ADMIN'",
        Integer.class
      )
    ).isEqualTo(1);
  }

  @Test
  void fractionalReturnsReverseAllTaxWithoutInventingRevenue() throws Exception {
    Shop shop = shop("tax-return@example.test");
    UUID p = product(shop);
    opening(shop, p, "3");
    db.update(
      "update products set selling_price=0.05,tax_rate=10 where id=?",
      p
    );
    var request = new LinkedHashMap<String, Object>(sale(shop, p, "3"));
    request.put(
      "items",
      List.of(
        Map.of(
          "productId",
          p,
          "quantity",
          "3",
          "discount",
          "0",
          "expectedPrice",
          "0.05",
          "expectedTaxRate",
          "10"
        )
      )
    );
    request.put(
      "payments",
      List.of(Map.of("method", "BANK", "amount", "0.17"))
    );
    UUID sale = UUID.randomUUID();
    send("POST", "/sales", shop.session(), request, sale).andExpect(
      status().isOk()
    );
    UUID item = db.queryForObject(
      "select id from sale_items where sale_id=?",
      UUID.class,
      sale
    );
    for (int i = 0; i < 3; i++) send(
      "POST",
      "/returns",
      shop.session(),
      Map.of(
        "saleId",
        sale,
        "reason",
        "Fractional tax reversal",
        "method",
        "BANK",
        "items",
        List.of(Map.of("saleItemId", item, "quantity", "1", "restock", true))
      ),
      UUID.randomUUID()
    ).andExpect(status().isOk());
    String today = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();
    send(
      "GET",
      "/reports/summary?branchId=" +
        shop.branch() +
        "&from=" +
        today +
        "&to=" +
        today,
      shop.session(),
      null,
      null
    )
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.returned_tax").value(0.02))
      .andExpect(jsonPath("$.net_sales").value(0))
      .andExpect(jsonPath("$.gross_profit").value(0));
  }

  @Test
  void operatorRecoveryRevokesSessionsAndRequiresPasswordReplacement() throws Exception {
    Shop shop = shop("recovery@example.test");
    UUID owner = db.queryForObject(
      "select id from users where email='recovery@example.test'",
      UUID.class
    );
    Session admin = login("admin@example.test", PASSWORD);
    String replacement = "Synthetic-recovery-passphrase-2026";
    send(
      "POST",
      "/admin/users/" + owner + "/credentials",
      shop.session(),
      Map.of(
        "temporaryPassword",
        replacement,
        "reason",
        "Synthetic verification"
      ),
      null
    ).andExpect(status().isForbidden());
    send(
      "POST",
      "/admin/users/" + owner + "/credentials",
      admin,
      Map.of(
        "temporaryPassword",
        replacement,
        "reason",
        "Synthetic verification"
      ),
      null
    ).andExpect(status().isNoContent());
    send("GET", "/auth/me", shop.session(), null, null).andExpect(
      status().isUnauthorized()
    );
    Session recovered = login("recovery@example.test", replacement);
    send("GET", "/auth/me", recovered, null, null)
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.mustChangePassword").value(true));
    send(
      "GET",
      "/products?branchId=" + shop.branch(),
      recovered,
      null,
      null
    ).andExpect(status().isForbidden());
    assertThat(
      db.queryForObject(
        "select count(*) from audit_logs where action='CREDENTIAL_RECOVERY'",
        Integer.class
      )
    ).isEqualTo(1);
    assertThat(
      db.queryForObject(
        "select password_hash from users where id=?",
        String.class,
        owner
      )
    ).doesNotContain(replacement);
  }

  java.net.http.HttpResponse<String> live(
    String method,
    String path,
    Session session,
    Object body
  ) throws Exception {
    var builder = java.net.http.HttpRequest.newBuilder(
      java.net.URI.create("http://127.0.0.1:" + httpPort + "/api/v1" + path)
    ).timeout(java.time.Duration.ofSeconds(15));
    if (session != null) builder
      .header(
        "Cookie",
        session.cookie().getName() + "=" + session.cookie().getValue()
      )
      .header("X-CSRF-Token", session.csrf());
    builder.method(
      method,
      body == null
        ? java.net.http.HttpRequest.BodyPublishers.noBody()
        : java.net.http.HttpRequest.BodyPublishers.ofString(
            json.writeValueAsString(body)
          )
    );
    if (body != null) builder.header("Content-Type", "application/json");
    return java.net.http.HttpClient.newHttpClient().send(
      builder.build(),
      java.net.http.HttpResponse.BodyHandlers.ofString()
    );
  }

  Session liveLogin(String email, String password) throws Exception {
    var response = live(
      "POST",
      "/auth/login",
      null,
      Map.of("email", email, "password", password)
    );
    assertThat(response.statusCode()).isEqualTo(200);
    String token = response
      .headers()
      .firstValue("set-cookie")
      .orElseThrow()
      .split(";", 2)[0]
      .substring("sd_session=".length());
    return new Session(
      new Cookie("sd_session", token),
      json.readTree(response.body()).get("csrfToken").asText()
    );
  }

  @Test
  void actualHttpOnboardingHealthCookiesAndForcedChangeWork() throws Exception {
    var health = live("GET", "/health", null, null);
    assertThat(health.statusCode()).isEqualTo(200);
    assertThat(
      health.headers().firstValue("X-Request-ID").orElseThrow()
    ).matches("[0-9a-f-]{36}");
    Session admin = liveLogin("admin@example.test", PASSWORD);
    var created = live(
      "POST",
      "/admin/businesses",
      admin,
      business("http-owner@example.test")
    );
    assertThat(created.statusCode()).isEqualTo(201);
    String temporary = json
      .readTree(created.body())
      .get("temporaryPassword")
      .asText();
    Session owner = liveLogin("http-owner@example.test", temporary);
    assertThat(live("GET", "/branches", owner, null).statusCode()).isEqualTo(
      403
    );
    assertThat(
      live(
        "POST",
        "/auth/password",
        owner,
        Map.of("currentPassword", temporary, "newPassword", PASSWORD)
      ).statusCode()
    ).isEqualTo(200);
    owner = liveLogin("http-owner@example.test", PASSWORD);
    assertThat(live("GET", "/branches", owner, null).statusCode()).isEqualTo(
      200
    );
    assertThat(
      live("GET", "/admin/overview", owner, null).statusCode()
    ).isEqualTo(403);
  }

  @Test
  void ownerProvisionedManagerCanOperateOnlyAssignedBranch() throws Exception {
    Shop shop = shop("manager-owner@example.test");
    UUID p = product(shop);
    opening(shop, p, "2");
    var employee = send(
      "POST",
      "/employees",
      shop.session(),
      Map.of(
        "name",
        "Synthetic manager",
        "email",
        "provisioned-manager@example.test",
        "role",
        "MANAGER",
        "branchId",
        shop.branch()
      ),
      null
    )
      .andExpect(status().isCreated())
      .andReturn()
      .getResponse();
    String temporary = json
      .readTree(employee.getContentAsString())
      .get("temporaryPassword")
      .asText();
    Session manager = login("provisioned-manager@example.test", temporary);
    send(
      "POST",
      "/auth/password",
      manager,
      Map.of("currentPassword", temporary, "newPassword", PASSWORD),
      null
    ).andExpect(status().isOk());
    manager = login("provisioned-manager@example.test", PASSWORD);
    UUID device = UUID.randomUUID();
    send(
      "POST",
      "/devices",
      manager,
      Map.of("id", device, "name", "Synthetic manager device"),
      null
    ).andExpect(status().isOk());
    Shop managed = new Shop(manager, shop.business(), shop.branch(), device);
    opening(managed, p, "1");
    send(
      "POST",
      "/sales",
      manager,
      sale(managed, p, "1"),
      UUID.randomUUID()
    ).andExpect(status().isOk());
    send("GET", "/employees", manager, null, null).andExpect(
      status().isForbidden()
    );
    UUID other = UUID.randomUUID();
    db.update(
      "insert into branches(id,business_id,name) values(?,?,'Synthetic other branch')",
      other,
      shop.business()
    );
    send("GET", "/products?branchId=" + other, manager, null, null).andExpect(
      status().isForbidden()
    );
  }

  @Test
  void stagingGuardAcceptsRestrictedRoleAndRejectsSchemaCreatePrivilege() {
    new org.springframework.transaction.support.TransactionTemplate(
      transactions
    ).executeWithoutResult(status -> {
      String role = "guard_" + UUID.randomUUID().toString().replace("-", "");
      String schema = "schema_" + UUID.randomUUID().toString().replace("-", "");
      db.execute(
        "create role " +
          role +
          " nologin nosuperuser nocreatedb nocreaterole nobypassrls"
      );
      db.execute("create schema " + schema);
      db.execute("grant usage on schema " + schema + " to " + role);
      db.execute("set local role " + role);
      db.execute("set local search_path=" + schema);
      var guard = new StagingGuard().verifyStagingDatabase(
        db,
        "jdbc:postgresql://db.example.test/dukaan?sslmode=verify-full",
        role,
        "synthetic_migrator",
        schema
      );
      guard.afterSingletonsInstantiated();
      db.execute("reset role");
      db.execute("grant create on schema " + schema + " to " + role);
      db.execute("set local role " + role);
      assertThatThrownBy(guard::afterSingletonsInstantiated)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("excessive");
      status.setRollbackOnly();
    });
  }
}
