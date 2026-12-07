package com.smartdukaan.pos;

import static org.springframework.http.HttpStatus.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
class CatalogController {

  final JdbcTemplate db;
  final RetailAccess access;
  final ObjectMapper json;
  final BCryptPasswordEncoder encoder;

  CatalogController(
    JdbcTemplate db,
    RetailAccess access,
    ObjectMapper json,
    BCryptPasswordEncoder encoder
  ) {
    this.db = db;
    this.access = access;
    this.json = json;
    this.encoder = encoder;
  }

  record Named(@NotBlank @Size(max = 120) String name) {}

  record Product(
    @NotBlank @Size(max = 180) String name,
    @NotBlank @Size(max = 80) String sku,
    @Size(max = 120) String barcode,
    @NotBlank @Size(max = 20) String unit,
    @NotNull
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 2)
    BigDecimal sellingPrice,
    @NotNull
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 4)
    BigDecimal purchasePrice,
    @NotNull
    @DecimalMin("0")
    @DecimalMax("100")
    @Digits(integer = 3, fraction = 3)
    BigDecimal taxRate,
    @NotNull
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 3)
    BigDecimal minimumStock,
    UUID categoryId,
    UUID brandId,
    UUID parentId,
    @NotNull @Size(max = 30) Map<String, String> attributes,
    boolean archived,
    @Min(1) long version
  ) {}

  record Employee(
    @NotBlank @Size(max = 120) String name,
    @NotBlank @Email @Size(max = 254) String email,
    @Pattern(regexp = "MANAGER|CASHIER|INVENTORY|ACCOUNTANT")
    @NotNull
    String role,
    @NotNull UUID branchId
  ) {}

  record Active(boolean active) {}

  record Device(@NotNull UUID id, @NotBlank @Size(max = 120) String name) {}

  @GetMapping("/branches")
  List<Map<String, Object>> branches() {
    UUID b = access.read();
    if (AuthController.actor().role().equals("OWNER")) return db.queryForList(
      "select * from branches where business_id=? order by created_at",
      b
    );
    return db.queryForList(
      "select b.* from branches b join users u on u.business_id=b.business_id and u.branch_id=b.id where u.id=?",
      AuthController.actor().id()
    );
  }

  @PostMapping("/branches")
  @ResponseStatus(CREATED)
  @Transactional
  Map<String, Object> branch(@Valid @RequestBody Named input) {
    UUID b = access.tenant("OWNER");
    db.queryForList("select id from businesses where id=? for update", b);
    int max = db.queryForObject(
      "select p.max_branches from subscriptions s join subscription_plans p on p.id=s.plan_id where s.business_id=?",
      Integer.class,
      b
    );
    if (
      db.queryForObject(
        "select count(*) from branches where business_id=?",
        Integer.class,
        b
      ) >= max
    ) throw new ResponseStatusException(
      CONFLICT,
      "Your plan's branch limit has been reached."
    );
    UUID id = UUID.randomUUID();
    db.update(
      "insert into branches(id,business_id,name) values(?,?,?)",
      id,
      b,
      input.name().trim()
    );
    access.audit(b, "BRANCH_CREATED", id);
    return Map.of("id", id);
  }

  @GetMapping({ "/categories", "/brands" })
  List<Map<String, Object>> names(jakarta.servlet.http.HttpServletRequest req) {
    UUID b = access.read();
    String table = req.getRequestURI().endsWith("/brands")
      ? "brands"
      : "categories";
    return db.queryForList(
      "select * from " + table + " where business_id=? order by name",
      b
    );
  }

  @PostMapping({ "/categories", "/brands" })
  @ResponseStatus(CREATED)
  @Transactional
  Map<String, Object> named(
    @Valid @RequestBody Named input,
    jakarta.servlet.http.HttpServletRequest req
  ) {
    UUID b = access.stock(),
      id = UUID.randomUUID();
    String table = req.getRequestURI().endsWith("/brands")
      ? "brands"
      : "categories";
    db.update(
      "insert into " + table + "(id,business_id,name) values(?,?,?)",
      id,
      b,
      input.name().trim()
    );
    access.audit(b, "CATALOG_GROUP_CREATED", id);
    return Map.of("id", id);
  }

  @GetMapping("/products")
  Map<String, Object> products(
    @RequestParam UUID branchId,
    @RequestParam(defaultValue = "") String search,
    @RequestParam(defaultValue = "1") int page,
    @RequestParam(defaultValue = "false") boolean lowStock
  ) {
    UUID b = access.read();
    access.branch(b, branchId);
    if (
      page < 1 || page > 100000 || search.length() > 180
    ) throw new ResponseStatusException(BAD_REQUEST, "Invalid search.");
    String where =
      " where p.business_id=? and p.archived=false and (strpos(lower(p.name),lower(?))>0 or p.barcode=? or strpos(lower(p.sku),lower(?))>0)" +
      (lowStock ? " and coalesce(i.quantity,0)<=p.minimum_stock" : "");
    String from =
      " from products p left join inventory i on i.business_id=p.business_id and i.product_id=p.id and i.branch_id=?";
    var items = db.queryForList(
      "select p.*,coalesce(i.quantity,0) as quantity,coalesce(i.average_cost,p.purchase_price) as average_cost" +
        from +
        where +
        " order by p.name,p.id limit 100 offset ?",
      branchId,
      b,
      search,
      search,
      search,
      (page - 1) * 100
    );
    items.forEach(row -> {
      try {
        row.put(
          "attributes",
          json.readValue(row.get("attributes").toString(), Map.class)
        );
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    });
    if (AuthController.actor().role().equals("CASHIER")) items.forEach(r -> {
      r.remove("purchase_price");
      r.remove("average_cost");
    });
    return Map.of(
      "items",
      items,
      "total",
      db.queryForObject(
        "select count(*)" + from + where,
        Long.class,
        branchId,
        b,
        search,
        search,
        search
      ),
      "page",
      page,
      "pageSize",
      100
    );
  }

  @GetMapping("/barcodes/{code}")
  Map<String, Object> barcode(
    @PathVariable String code,
    @RequestParam UUID branchId
  ) {
    UUID b = access.read();
    access.branch(b, branchId);
    var rows = db.queryForList(
      "select p.id from products p where business_id=? and barcode=? and archived=false",
      b,
      code
    );
    if (rows.isEmpty()) throw new ResponseStatusException(
      NOT_FOUND,
      "Barcode not found."
    );
    return rows.getFirst();
  }

  void validateProduct(UUID b, Product p) {
    if (p.categoryId() != null) access.reference(
      "categories",
      b,
      p.categoryId()
    );
    if (p.brandId() != null) access.reference("brands", b, p.brandId());
    if (p.parentId() != null) access.reference("products", b, p.parentId());
    if (
      p
        .attributes()
        .entrySet()
        .stream()
        .anyMatch(
          e ->
            e.getKey().length() > 80 ||
            e.getValue() == null ||
            e.getValue().length() > 240
        )
    ) throw new ResponseStatusException(
      BAD_REQUEST,
      "Invalid product attributes."
    );
  }

  String attributes(Product p) {
    try {
      return json.writeValueAsString(p.attributes());
    } catch (Exception e) {
      throw new IllegalArgumentException();
    }
  }

  @PostMapping("/products")
  @ResponseStatus(CREATED)
  @Transactional
  Map<String, Object> product(@Valid @RequestBody Product p) {
    UUID b = access.stock(),
      id = UUID.randomUUID();
    validateProduct(b, p);
    db.update(
      "insert into products(id,business_id,name,sku,barcode,unit,selling_price,purchase_price,tax_rate,minimum_stock,category_id,brand_id,parent_id,attributes) values(?,?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb)",
      id,
      b,
      p.name().trim(),
      p.sku().trim(),
      p.barcode() == null || p.barcode().isBlank() ? null : p.barcode().trim(),
      p.unit(),
      p.sellingPrice(),
      p.purchasePrice(),
      p.taxRate(),
      p.minimumStock(),
      p.categoryId(),
      p.brandId(),
      p.parentId(),
      attributes(p)
    );
    access.audit(b, "PRODUCT_CREATED", id);
    return Map.of("id", id);
  }

  @PutMapping("/products/{id}")
  @Transactional
  void edit(@PathVariable UUID id, @Valid @RequestBody Product p) {
    UUID b = access.stock();
    validateProduct(b, p);
    if (id.equals(p.parentId())) throw new ResponseStatusException(
      BAD_REQUEST,
      "A product cannot be its own variant parent."
    );
    int n = db.update(
      "update products set name=?,sku=?,barcode=?,unit=?,selling_price=?,purchase_price=?,tax_rate=?,minimum_stock=?,category_id=?,brand_id=?,parent_id=?,attributes=?::jsonb,archived=?,version=version+1,updated_at=now() where business_id=? and id=? and version=?",
      p.name().trim(),
      p.sku().trim(),
      p.barcode() == null || p.barcode().isBlank() ? null : p.barcode().trim(),
      p.unit(),
      p.sellingPrice(),
      p.purchasePrice(),
      p.taxRate(),
      p.minimumStock(),
      p.categoryId(),
      p.brandId(),
      p.parentId(),
      attributes(p),
      p.archived(),
      b,
      id,
      p.version()
    );
    if (n == 0) throw new ResponseStatusException(
      CONFLICT,
      "Product changed on another device. Refresh before editing."
    );
    access.audit(b, "PRODUCT_UPDATED", id);
  }

  @GetMapping("/employees")
  List<Map<String, Object>> employees() {
    UUID b = access.tenant("OWNER");
    return db.queryForList(
      "select u.id,u.name,u.email,u.role,u.active,u.branch_id,b.name as branch_name from users u left join branches b on b.id=u.branch_id and b.business_id=u.business_id where u.business_id=? order by u.created_at",
      b
    );
  }

  @PostMapping("/employees")
  @ResponseStatus(CREATED)
  @Transactional
  Map<String, Object> employee(@Valid @RequestBody Employee input) {
    UUID b = access.tenant("OWNER");
    access.branch(b, input.branchId());
    UUID id = UUID.randomUUID();
    String temporary = AuthController.random();
    db.update(
      "insert into users(id,business_id,branch_id,name,email,password_hash,role) values(?,?,?,?,?,?,?)",
      id,
      b,
      input.branchId(),
      input.name().trim(),
      input.email().trim().toLowerCase(Locale.ROOT),
      encoder.encode(temporary),
      input.role()
    );
    access.audit(b, "EMPLOYEE_CREATED", id);
    return Map.of(
      "id",
      id,
      "temporaryPassword",
      temporary,
      "email",
      input.email()
    );
  }

  @PatchMapping("/employees/{id}")
  @Transactional
  void active(@PathVariable UUID id, @RequestBody Active input) {
    UUID b = access.tenant("OWNER");
    if (
      db.update(
        "update users set active=? where business_id=? and id=? and role<>'OWNER'",
        input.active(),
        b,
        id
      ) == 0
    ) throw new ResponseStatusException(NOT_FOUND, "Employee not found.");
    db.update("delete from sessions where user_id=?", id);
    access.audit(b, "EMPLOYEE_ACCESS_CHANGED", id);
  }

  @GetMapping("/devices")
  List<Map<String, Object>> devices() {
    UUID b = access.read();
    return db.queryForList(
      "select id,name,revoked,last_seen_at from sync_devices where business_id=? and user_id=? order by last_seen_at desc",
      b,
      AuthController.actor().id()
    );
  }

  @PostMapping("/devices")
  @Transactional
  Map<String, Object> device(@Valid @RequestBody Device input) {
    UUID b = access.read();
    db.queryForList("select id from businesses where id=? for update", b);
    var existing = db.queryForList(
      "select * from sync_devices where id=?",
      input.id()
    );
    if (!existing.isEmpty()) {
      var d = existing.getFirst();
      if (
        !b.equals(d.get("business_id")) ||
        !AuthController.actor().id().equals(d.get("user_id")) ||
        (Boolean) d.get("revoked")
      ) throw new ResponseStatusException(
        CONFLICT,
        "Device registration is not available."
      );
      db.update(
        "update sync_devices set last_seen_at=now() where id=?",
        input.id()
      );
      return Map.of("id", input.id());
    }
    int limit = db.queryForObject(
      "select p.max_devices from subscriptions s join subscription_plans p on p.id=s.plan_id where s.business_id=?",
      Integer.class,
      b
    );
    if (
      db.queryForObject(
        "select count(*) from sync_devices where business_id=? and revoked=false",
        Integer.class,
        b
      ) >= limit
    ) throw new ResponseStatusException(
      CONFLICT,
      "Device limit reached. Revoke an unused device."
    );
    db.update(
      "insert into sync_devices(id,business_id,user_id,name) values(?,?,?,?)",
      input.id(),
      b,
      AuthController.actor().id(),
      input.name()
    );
    access.audit(b, "DEVICE_REGISTERED", input.id());
    return Map.of("id", input.id());
  }

  @DeleteMapping("/devices/{id}")
  @Transactional
  void revoke(@PathVariable UUID id) {
    UUID b = access.read();
    int changed = AuthController.actor().role().equals("OWNER")
      ? db.update(
          "update sync_devices set revoked=true where business_id=? and id=?",
          b,
          id
        )
      : db.update(
          "update sync_devices set revoked=true where business_id=? and user_id=? and id=?",
          b,
          AuthController.actor().id(),
          id
        );
    if (changed == 0) throw new ResponseStatusException(
      NOT_FOUND,
      "Device not found."
    );
    access.audit(b, "DEVICE_REVOKED", id);
  }
}
