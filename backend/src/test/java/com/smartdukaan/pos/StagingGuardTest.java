package com.smartdukaan.pos;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class StagingGuardTest {

  @Test
  void requiresVerifiedTlsAndSeparatedIdentities() {
    StagingGuard.validate(
      "jdbc:postgresql://db.example.test/dukaan?sslmode=verify-full",
      "dukaan_app",
      "dukaan_migrator"
    );
    for (String url : new String[] {
      "jdbc:postgresql://db/dukaan",
      "jdbc:postgresql://db/dukaan?sslmode=require",
      "jdbc:postgresql://db/dukaan?sslmode=verify-full&%73slmode=disable",
      "jdbc:postgresql://db/dukaan?sslmode=verify-full&sslhostnameverifier=unsafe",
      "jdbc:postgresql://db/dukaan?sslmode=verify-full&sslmode=disable",
      "jdbc:postgresql://user:private@db/dukaan?sslmode=verify-full",
    })
      assertThatThrownBy(() ->
        StagingGuard.validate(url, "dukaan_app", "dukaan_migrator")
      )
        .isInstanceOf(IllegalStateException.class)
        .hasMessageNotContaining("private");
    assertThatThrownBy(() ->
      StagingGuard.validate(
        "jdbc:postgresql://db/dukaan?sslmode=verify-full",
        "postgres",
        "postgres"
      )
    ).isInstanceOf(IllegalStateException.class);
  }
}
