package com.smartdukaan.pos;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class AmountsTest {

  BigDecimal d(String v) {
    return new BigDecimal(v);
  }

  @Test
  void quantityDiscountAndExclusiveTaxUseDecimalRounding() {
    var line = Amounts.line(
      d("1.125"),
      d("99.95"),
      d("60"),
      d("5.00"),
      d("17")
    );
    assertThat(line.subtotal()).isEqualByComparingTo("112.44");
    assertThat(line.tax()).isEqualByComparingTo("18.26");
    assertThat(line.total()).isEqualByComparingTo("125.70");
    assertThat(line.cogs()).isEqualByComparingTo("67.50");
  }

  @Test
  void discountCannotExceedLineValue() {
    assertThatThrownBy(() ->
      Amounts.line(d("1"), d("10"), d("5"), d("11"), d("0"))
    ).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void repeatedPartialReturnsNeverLoseOrCreatePennies() {
    BigDecimal sum = Amounts.ZERO;
    for (int i = 0; i < 3; i++) sum = sum.add(
      Amounts.proportional(d("10"), d("1"), d("3"), new BigDecimal(i))
    );
    assertThat(sum).isEqualByComparingTo("10.00");
  }
}
