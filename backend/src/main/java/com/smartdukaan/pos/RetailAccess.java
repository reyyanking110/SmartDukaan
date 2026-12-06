package com.smartdukaan.pos;

import static org.springframework.http.HttpStatus.*;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class RetailAccess {

  final JdbcTemplate db;

  RetailAccess(JdbcTemplate db) {
    this.db = db;
  }

  UUID tenant(String... roles) {
    Actor a = AuthController.actor();
    if (
      a.businessId() == null || !Set.of(roles).contains(a.role())
    ) throw new ResponseStatusException(
      FORBIDDEN,
      "You do not have permission for this operation."
    );
    if (
      db.queryForObject(
        "select count(*) from subscriptions where business_id=? and expires_at>now()",
        Integer.class,
        a.businessId()
      ) == 0
    ) throw new ResponseStatusException(
      FORBIDDEN,
      "Subscription expired. Contact your administrator."
    );
    return a.businessId();
  }

  UUID read() {
    return tenant("OWNER", "MANAGER", "CASHIER", "INVENTORY", "ACCOUNTANT");
  }

  UUID manage() {
    return tenant("OWNER", "MANAGER");
  }

  UUID stock() {
    return tenant("OWNER", "MANAGER", "INVENTORY");
  }

  UUID finance() {
    return tenant("OWNER", "MANAGER", "ACCOUNTANT");
  }

  UUID sell() {
    return tenant("OWNER", "MANAGER", "CASHIER");
  }

  void branch(UUID business, UUID branch) {
    if (
      branch == null ||
      db.queryForObject(
        "select count(*) from branches where business_id=? and id=?",
        Integer.class,
        business,
        branch
      ) != 1
    ) throw new ResponseStatusException(NOT_FOUND, "Branch not found.");
    var assigned = db.queryForObject(
      "select branch_id from users where id=?",
      UUID.class,
      AuthController.actor().id()
    );
    if (
      !AuthController.actor().role().equals("OWNER") &&
      (assigned == null || !assigned.equals(branch))
    ) throw new ResponseStatusException(
      FORBIDDEN,
      "This branch is not assigned to you."
    );
  }

  void reference(String table, UUID business, UUID id) {
    if (
      !Set.of(
        "products",
        "categories",
        "brands",
        "customers",
        "suppliers",
        "sales",
        "sync_devices"
      ).contains(table)
    ) throw new IllegalArgumentException();
    if (
      id == null ||
      db.queryForObject(
        "select count(*) from " + table + " where business_id=? and id=?",
        Integer.class,
        business,
        id
      ) != 1
    ) throw new ResponseStatusException(NOT_FOUND, "Record not found.");
  }

  void audit(UUID business, String action, UUID reference) {
    db.update(
      "insert into audit_logs(id,actor_id,business_id,action,details) values(?,?,?,?,jsonb_build_object('reference',?::text))",
      UUID.randomUUID(),
      AuthController.actor().id(),
      business,
      action,
      reference.toString()
    );
  }
}
