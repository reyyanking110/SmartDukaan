package com.smartdukaan.pos;

import java.math.*;

class Amounts {

  static final BigDecimal ZERO = new BigDecimal("0.00");

  static BigDecimal money(BigDecimal n) {
    return n.setScale(2, RoundingMode.HALF_UP);
  }

  static BigDecimal decimal(Object n) {
    return n == null ? ZERO : new BigDecimal(n.toString());
  }

  record Line(
    BigDecimal subtotal,
    BigDecimal discount,
    BigDecimal tax,
    BigDecimal total,
    BigDecimal cogs
  ) {}

  static Line line(
    BigDecimal quantity,
    BigDecimal price,
    BigDecimal cost,
    BigDecimal discount,
    BigDecimal taxRate
  ) {
    if (
      quantity.signum() <= 0 ||
      quantity.scale() > 3 ||
      price.signum() < 0 ||
      cost.signum() < 0 ||
      discount.signum() < 0 ||
      discount.scale() > 2 ||
      taxRate.signum() < 0 ||
      taxRate.compareTo(new BigDecimal("100")) > 0
    ) throw new IllegalArgumentException("Invalid amounts");
    BigDecimal sub = money(price.multiply(quantity));
    if (discount.compareTo(sub) > 0) throw new IllegalArgumentException(
      "Discount exceeds line subtotal"
    );
    BigDecimal tax = money(
      sub.subtract(discount).multiply(taxRate).divide(new BigDecimal("100"))
    );
    return new Line(
      sub,
      discount,
      tax,
      sub.subtract(discount).add(tax),
      money(cost.multiply(quantity))
    );
  }

  static BigDecimal proportional(
    BigDecimal original,
    BigDecimal quantity,
    BigDecimal totalQuantity,
    BigDecimal alreadyReturned
  ) {
    // Cumulative rounding refunds the exact original amount on the last return.
    return money(
      original
        .multiply(quantity.add(alreadyReturned))
        .divide(totalQuantity, 8, RoundingMode.HALF_UP)
    ).subtract(
      money(
        original
          .multiply(alreadyReturned)
          .divide(totalQuantity, 8, RoundingMode.HALF_UP)
      )
    );
  }
}
