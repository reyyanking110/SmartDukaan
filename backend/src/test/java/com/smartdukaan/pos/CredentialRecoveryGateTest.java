package com.smartdukaan.pos;

import static org.assertj.core.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class CredentialRecoveryGateTest {

  @Test
  void recoveryDisabledByDefaultDoesNotTouchDatabaseOrCredentials() {
    var controller = new CredentialRecovery(null, null, false);
    assertThatThrownBy(() ->
      controller.reset(
        UUID.randomUUID(),
        new CredentialRecovery.Reset(
          "Synthetic-only-passphrase",
          "Synthetic test"
        )
      )
    ).isInstanceOfSatisfying(ResponseStatusException.class, e ->
      assertThat(e.getStatusCode().value()).isEqualTo(404)
    );
  }
}
