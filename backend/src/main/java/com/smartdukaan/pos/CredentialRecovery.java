package com.smartdukaan.pos;

import static org.springframework.http.HttpStatus.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Operator-assisted, not public email recovery. Must stay behind verified admin MFA. */
@RestController
@RequestMapping("/api/v1/admin/users")
class CredentialRecovery {

  final JdbcTemplate db;
  final BCryptPasswordEncoder encoder;
  final boolean enabled;

  CredentialRecovery(
    JdbcTemplate db,
    BCryptPasswordEncoder encoder,
    @Value("${app.credential-recovery-enabled:false}") boolean enabled
  ) {
    this.db = db;
    this.encoder = encoder;
    this.enabled = enabled;
  }

  record Reset(
    @NotBlank @Size(min = 16, max = 200) String temporaryPassword,
    @NotBlank @Size(max = 240) String reason
  ) {}

  @PostMapping("/{id}/credentials")
  @ResponseStatus(NO_CONTENT)
  @Transactional
  void reset(@PathVariable UUID id, @Valid @RequestBody Reset input) {
    if (!enabled) throw new ResponseStatusException(
      NOT_FOUND,
      "Recovery is not enabled."
    );
    Actor actor = AuthController.actor();
    if (
      !actor.role().equals("SUPER_ADMIN") || actor.id().equals(id)
    ) throw new ResponseStatusException(
      FORBIDDEN,
      "An independent authorized administrator is required."
    );
    var users = db.queryForList(
      "select id,business_id,password_hash from users where id=? and active=true for update",
      id
    );
    if (users.isEmpty()) throw new ResponseStatusException(
      NOT_FOUND,
      "Account not found."
    );
    if (
      encoder.matches(
        input.temporaryPassword(),
        users.getFirst().get("password_hash").toString()
      )
    ) throw new ResponseStatusException(
      BAD_REQUEST,
      "Supply a new temporary credential."
    );
    db.update(
      "update users set password_hash=?,must_change_password=true where id=?",
      encoder.encode(input.temporaryPassword()),
      id
    );
    db.update("delete from sessions where user_id=?", id);
    // No password or free-form reason in audit/logs; record reason code only.
    db.update(
      "insert into audit_logs(id,actor_id,business_id,action,details) values(?,?,?,'CREDENTIAL_RECOVERY',jsonb_build_object('reference',?::text,'reason','OPERATOR_VERIFIED_RECOVERY'))",
      UUID.randomUUID(),
      actor.id(),
      users.getFirst().get("business_id"),
      id.toString()
    );
  }
}
