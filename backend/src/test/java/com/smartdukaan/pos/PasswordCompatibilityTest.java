package com.smartdukaan.pos;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class PasswordCompatibilityTest {
  @Test
  void security7PreservesSha256PrehashedBcryptAccounts() {
    var encoder = new SecurityConfig().encoder();
    String raw = "legacy-passphrase-" + "é".repeat(50);
    // Historical implementation: SHA256 hex first, then BCrypt (no truncation).
    String historical = new BCryptPasswordEncoder(12).encode(AuthController.hash(raw));
    assertThat(encoder.matches(raw, historical)).isTrue();
    assertThat(encoder.matches(raw + "different", historical)).isFalse();
    String current = encoder.encode(raw);
    assertThat(new BCryptPasswordEncoder().matches(AuthController.hash(raw), current)).isTrue();
  }
}
