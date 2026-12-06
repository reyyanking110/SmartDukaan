package com.smartdukaan.pos;

import static org.springframework.http.HttpStatus.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
class PlatformController {

  final JdbcTemplate db;
  final BCryptPasswordEncoder encoder;

  PlatformController(JdbcTemplate db, BCryptPasswordEncoder encoder) {
    this.db = db;
    this.encoder = encoder;
  }

  record BusinessInput(
    @NotBlank @Size(max = 160) String name,
    @NotBlank @Size(max = 120) String ownerName,
    @NotBlank @Email @Size(max = 254) String email,
    @NotBlank @Size(max = 40) String contact,
    @NotBlank @Size(max = 80) String category,
    @NotBlank @Size(max = 120) String branchName,
    @NotNull UUID planId,
    @NotNull @Future Instant expiresAt
  ) {}

  record BusinessDetails(
    @NotBlank @Size(max = 160) String name,
    @NotBlank @Size(max = 120) String ownerName,
    @NotBlank @Size(max = 40) String contact,
    @NotBlank @Size(max = 80) String category
  ) {}

  @PutMapping("/admin/businesses/{id}")
  @Transactional
  void edit(@PathVariable UUID id, @Valid @RequestBody BusinessDetails input) {
    lock(id);
    db.update(
      "update businesses set name=?,owner_name=?,contact=?,category=? where id=?",
      input.name().trim(),
      input.ownerName().trim(),
      input.contact().trim(),
      input.category().trim(),
      id
    );
    db.update(
      "update users set name=? where business_id=? and role='OWNER'",
      input.ownerName().trim(),
      id
    );
    audit(id, "BUSINESS_UPDATED");
  }

  record BusinessStatus(
    @Pattern(regexp = "ACTIVE|SUSPENDED") @NotNull String status
  ) {}

  record SubscriptionInput(
    @NotNull UUID planId,
    @NotNull @Future Instant expiresAt
  ) {}

  void audit(UUID business, String action) {
    db.update(
      "insert into audit_logs(id,actor_id,business_id,action) values(?,?,?,?)",
      UUID.randomUUID(),
      AuthController.actor().id(),
      business,
      action
    );
  }

  @GetMapping("/admin/overview")
  Map<String, Object> overview() {
    var stats = db.queryForMap(
      "select count(*) as total, count(*) filter(where status='ACTIVE') as active, count(*) filter(where status='SUSPENDED') as suspended from businesses"
    );
    stats.putAll(
      db.queryForMap(
        "select count(*) filter(where expires_at>now()) as active_subscriptions,count(*) filter(where expires_at<=now()) as expired_subscriptions from subscriptions"
      )
    );
    stats.put(
      "recentBusinesses",
      db.queryForList(
        "select b.*,p.id as plan_id,p.name as plan_name,s.expires_at from businesses b join subscriptions s on s.business_id=b.id join subscription_plans p on p.id=s.plan_id order by b.created_at desc limit 5"
      )
    );
    return stats;
  }

  @GetMapping("/admin/plans")
  List<Map<String, Object>> plans() {
    return db.queryForList(
      "select * from subscription_plans order by monthly_price"
    );
  }

  @GetMapping("/admin/businesses")
  Map<String, Object> businesses(
    @RequestParam(defaultValue = "") String search,
    @RequestParam(defaultValue = "ALL") String status,
    @RequestParam(defaultValue = "1") int page,
    @RequestParam(defaultValue = "created") String sort
  ) {
    if (
      page < 1 ||
      page > 100000 ||
      search.length() > 160 ||
      !Set.of("ALL", "ACTIVE", "SUSPENDED", "EXPIRED").contains(status) ||
      !Set.of("created", "name", "expiry").contains(sort)
    ) throw new ResponseStatusException(BAD_REQUEST, "Invalid filters.");
    String filter =
      " where (b.name ilike ? escape '!' or u.email ilike ? escape '!' or b.owner_name ilike ? escape '!')";
    if (status.equals("EXPIRED")) filter += " and s.expires_at<=now()";
    else if (!status.equals("ALL")) filter += " and b.status='" + status + "'";
    String query =
      " from businesses b join subscriptions s on s.business_id=b.id join subscription_plans p on p.id=s.plan_id join users u on u.business_id=b.id and u.role='OWNER'";
    String order = switch (sort) {
      case "name" -> "b.name asc,b.id";
      case "expiry" -> "s.expires_at asc,b.id";
      default -> "b.created_at desc,b.id";
    };
    String term =
      "%" +
      search.replace("!", "!!").replace("%", "!%").replace("_", "!_") +
      "%";
    var items = db.queryForList(
      "select b.*,u.email,p.name as plan_name,p.id as plan_id,s.expires_at" +
        query +
        filter +
        " order by " +
        order +
        " limit 12 offset ?",
      term,
      term,
      term,
      (page - 1) * 12
    );
    Long total = db.queryForObject(
      "select count(*)" + query + filter,
      Long.class,
      term,
      term,
      term
    );
    return Map.of("items", items, "total", total, "page", page, "pageSize", 12);
  }

  @PostMapping("/admin/businesses")
  @ResponseStatus(CREATED)
  @Transactional
  Map<String, Object> create(@Valid @RequestBody BusinessInput input) {
    if (
      db.queryForObject(
        "select count(*) from subscription_plans where id=?",
        Integer.class,
        input.planId()
      ) == 0
    ) throw new ResponseStatusException(BAD_REQUEST, "Select a valid plan.");
    UUID business = UUID.randomUUID(),
      owner = UUID.randomUUID();
    String temporary = AuthController.random();
    db.update(
      "insert into businesses(id,name,owner_name,contact,category) values(?,?,?,?,?)",
      business,
      input.name().trim(),
      input.ownerName().trim(),
      input.contact().trim(),
      input.category().trim()
    );
    db.update(
      "insert into branches(id,business_id,name) values(?,?,?)",
      UUID.randomUUID(),
      business,
      input.branchName().trim()
    );
    db.update(
      "insert into users(id,business_id,email,name,password_hash,role) values(?,?,?,?,?,'OWNER')",
      owner,
      business,
      input.email().trim().toLowerCase(Locale.ROOT),
      input.ownerName().trim(),
      encoder.encode(temporary)
    );
    db.update(
      "insert into subscriptions(id,business_id,plan_id,expires_at) values(?,?,?,?)",
      UUID.randomUUID(),
      business,
      input.planId(),
      java.sql.Timestamp.from(input.expiresAt())
    );
    audit(business, "BUSINESS_CREATED");
    return Map.of(
      "id",
      business,
      "email",
      input.email().trim().toLowerCase(Locale.ROOT),
      "temporaryPassword",
      temporary
    );
  }

  void lock(UUID id) {
    if (
      db
        .queryForList("select id from businesses where id=? for update", id)
        .isEmpty()
    ) throw new ResponseStatusException(NOT_FOUND, "Business not found.");
  }

  @PatchMapping("/admin/businesses/{id}/status")
  @Transactional
  void status(@PathVariable UUID id, @Valid @RequestBody BusinessStatus input) {
    lock(id);
    db.update("update businesses set status=? where id=?", input.status(), id);
    if (input.status().equals("SUSPENDED")) db.update(
      "delete from sessions where user_id in (select id from users where business_id=?)",
      id
    );
    audit(id, "BUSINESS_" + input.status());
  }

  @PutMapping("/admin/businesses/{id}/subscription")
  @Transactional
  void subscription(
    @PathVariable UUID id,
    @Valid @RequestBody SubscriptionInput input
  ) {
    lock(id);
    if (
      db.queryForObject(
        "select count(*) from subscription_plans where id=?",
        Integer.class,
        input.planId()
      ) == 0
    ) throw new ResponseStatusException(BAD_REQUEST, "Select a valid plan.");
    db.update(
      "update subscriptions set plan_id=?,expires_at=?,updated_at=now() where business_id=?",
      input.planId(),
      java.sql.Timestamp.from(input.expiresAt()),
      id
    );
    audit(id, "SUBSCRIPTION_UPDATED");
  }

  @GetMapping("/admin/audit-logs")
  Map<String, Object> auditLogs(@RequestParam(defaultValue = "1") int page) {
    if (page < 1 || page > 100000) throw new ResponseStatusException(
      BAD_REQUEST,
      "Invalid page."
    );
    return Map.of(
      "items",
      db.queryForList(
        "select a.id,a.action,a.created_at,b.name as business_name,u.name as actor_name from audit_logs a left join businesses b on b.id=a.business_id left join users u on u.id=a.actor_id order by a.created_at desc,a.id limit 20 offset ?",
        (page - 1) * 20
      ),
      "total",
      db.queryForObject("select count(*) from audit_logs", Long.class),
      "page",
      page,
      "pageSize",
      20
    );
  }

  @GetMapping("/businesses/current")
  Map<String, Object> current() {
    UUID business = AuthController.actor().businessId();
    if (business == null) throw new ResponseStatusException(
      FORBIDDEN,
      "Use the platform console."
    );
    var result = db.queryForMap(
      "select b.*,s.expires_at,p.name as plan_name,p.max_branches,p.max_devices from businesses b join subscriptions s on s.business_id=b.id join subscription_plans p on p.id=s.plan_id where b.id=?",
      business
    );
    result.put(
      "branches",
      AuthController.actor().role().equals("OWNER") ? db.queryForList(
        "select id,name from branches where business_id=? order by created_at", business
      ) : db.queryForList("select b.id,b.name from branches b join users u on u.business_id=b.business_id and u.branch_id=b.id where u.id=?",AuthController.actor().id())
    );
    return result;
  }
}
