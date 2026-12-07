package com.smartdukaan.pos;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;

class IdempotencyHashTest {

  final ObjectMapper json = new ObjectMapper();
  final RetailService service = new RetailService(null, null, json);

  @Test
  void preservesPersistedJackson2DecimalAndHashContract() {
    var payload = new LinkedHashMap<String, Object>();
    payload.put("id", "customer");
    payload.put("payment", Map.of("amount", new java.math.BigDecimal("10.00")));
    // Literal pre-upgrade wire representation, not serialized by the candidate mapper.
    String legacyWire = "{\"id\":\"customer\",\"payment\":{\"amount\":10.00}}";
    assertThat(service.requestHashes("customer-payment", payload).iterator().next())
      .isEqualTo(AuthController.hash("customer-payment:" + legacyWire));
  }

  @Test
  void canonicalHashSurvivesMapOrderChanges() throws Exception {
    var first = new LinkedHashMap<String, Object>();
    first.put("id", "customer");
    first.put("payment", Map.of("amount", "10.00"));
    var reversed = new LinkedHashMap<String, Object>();
    reversed.put("payment", Map.of("amount", "10.00"));
    reversed.put("id", "customer");
    assertThat(
      service.requestHashes("customer-payment", first).iterator().next()
    ).isEqualTo(
      service.requestHashes("customer-payment", reversed).iterator().next()
    );
    String legacy = AuthController.hash(
      "customer-payment:" + json.writeValueAsString(reversed)
    );
    assertThat(service.requestHashes("customer-payment", first)).contains(
      legacy
    );
  }

  @Test
  void differentPayloadsDoNotMatchCompatibleLegacyHashes() {
    assertThat(
      service.requestHashes(
        "customer-payment",
        Map.of("id", "a", "payment", "10")
      )
    ).doesNotContainAnyElementsOf(
      service.requestHashes(
        "customer-payment",
        Map.of("id", "a", "payment", "11")
      )
    );
  }
}
