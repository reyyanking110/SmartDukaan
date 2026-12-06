package com.smartdukaan.pos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

class RetailCommands {

  record SaleLine(
    @NotNull UUID productId,
    @NotNull
    @DecimalMin("0.001")
    @Digits(integer = 10, fraction = 3)
    BigDecimal quantity,
    @NotNull
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 2)
    BigDecimal discount,
    @NotNull @DecimalMin("0") BigDecimal expectedPrice,
    @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal expectedTaxRate
  ) {}

  record Tender(
    @NotNull @Pattern(regexp = "CASH|CARD|BANK|OTHER") String method,
    @NotNull
    @DecimalMin("0.01")
    @Digits(integer = 12, fraction = 2)
    BigDecimal amount
  ) {}

  record Sale(
    @NotNull UUID branchId,
    UUID customerId,
    @NotNull UUID deviceId,
    @NotNull @PastOrPresent Instant occurredAt,
    @NotEmpty @Size(max = 100) List<@Valid SaleLine> items,
    @NotNull @Size(max = 8) List<@Valid Tender> payments
  ) {}

  record Adjustment(
    @NotNull UUID branchId,
    @NotNull UUID productId,
    @NotNull @Digits(integer = 10, fraction = 3) BigDecimal quantity,
    @NotNull
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 4)
    BigDecimal unitCost,
    @NotBlank @Size(max = 240) String reason
  ) {}

  record Transfer(
    @NotNull UUID sourceBranchId,
    @NotNull UUID targetBranchId,
    @NotNull UUID productId,
    @NotNull
    @DecimalMin("0.001")
    @Digits(integer = 10, fraction = 3)
    BigDecimal quantity
  ) {}

  record PurchaseLine(
    @NotNull UUID productId,
    @NotNull
    @DecimalMin("0.001")
    @Digits(integer = 10, fraction = 3)
    BigDecimal quantity,
    @NotNull
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 4)
    BigDecimal unitCost
  ) {}

  record Purchase(
    @NotNull UUID branchId,
    @NotNull UUID supplierId,
    @NotBlank @Size(max = 120) String invoiceNumber,
    @NotEmpty @Size(max = 100) List<@Valid PurchaseLine> items,
    @NotNull
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 2)
    BigDecimal paid,
    @NotNull @Pattern(regexp = "CASH|CARD|BANK|OTHER") String method
  ) {}

  record PartyPayment(
    @NotNull UUID branchId,
    @NotNull
    @DecimalMin("0.01")
    @Digits(integer = 12, fraction = 2)
    BigDecimal amount,
    @NotNull @Pattern(regexp = "CASH|CARD|BANK|OTHER") String method
  ) {}

  record Expense(
    @NotNull UUID branchId,
    @NotBlank @Size(max = 80) String category,
    @NotBlank @Size(max = 240) String note,
    @NotNull
    @DecimalMin("0.01")
    @Digits(integer = 12, fraction = 2)
    BigDecimal amount,
    @NotNull @Pattern(regexp = "CASH|CARD|BANK|OTHER") String method,
    @NotNull @PastOrPresent LocalDate expenseDate
  ) {}

  record ReturnLine(
    @NotNull UUID saleItemId,
    @NotNull
    @DecimalMin("0.001")
    @Digits(integer = 10, fraction = 3)
    BigDecimal quantity,
    boolean restock
  ) {}

  record Refund(
    @NotNull UUID saleId,
    @NotBlank @Size(max = 240) String reason,
    @NotNull @Pattern(regexp = "CASH|CARD|BANK|OTHER") String method,
    @NotEmpty @Size(max = 100) List<@Valid ReturnLine> items
  ) {}
}
