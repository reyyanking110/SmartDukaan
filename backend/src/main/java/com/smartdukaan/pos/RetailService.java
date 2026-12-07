package com.smartdukaan.pos;

import static com.smartdukaan.pos.Amounts.*;
import static com.smartdukaan.pos.RetailCommands.*;
import static org.springframework.http.HttpStatus.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.*;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
class RetailService {

  final JdbcTemplate db;
  final RetailAccess access;
  final ObjectMapper json;

  RetailService(JdbcTemplate db, RetailAccess access, ObjectMapper json) {
    this.db = db;
    this.access = access;
    this.json = json;
  }

  Set<String> requestHashes(String operation, Object request) {
    try {
      Set<String> hashes = new LinkedHashSet<>();
      hashes.add(
        AuthController.hash(
          operation +
            ":" +
            json
              .writer()
              .with(
                com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS
              )
              .writeValueAsString(request)
        )
      );
      hashes.add(
        AuthController.hash(operation + ":" + json.writeValueAsString(request))
      );
      // Historical party-payment hashes used Map.of(id,payment), whose order
      // varies between JVM launches. Accept both legacy permutations unchanged.
      if (request instanceof Map<?, ?> map && map.size() == 2) {
        var entries = new ArrayList<>(map.entrySet());
        Collections.reverse(entries);
        Map<Object, Object> reverse = new LinkedHashMap<>();
        for (var entry : entries) reverse.put(entry.getKey(), entry.getValue());
        hashes.add(
          AuthController.hash(
            operation + ":" + json.writeValueAsString(reverse)
          )
        );
      }
      return hashes;
    } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
      throw new IllegalArgumentException("Invalid transaction payload", e);
    }
  }

  Map<String, Object> once(
    UUID b,
    UUID key,
    String operation,
    Object request,
    Supplier<Map<String, Object>> action
  ) {
    if (key == null) throw new ResponseStatusException(
      BAD_REQUEST,
      "Idempotency-Key is required."
    );
    Set<String> compatibleHashes = requestHashes(operation, request);
    String hash = compatibleHashes.iterator().next();
    db.queryForList(
      "select pg_advisory_xact_lock(hashtextextended(?,0))",
      b + ":" + key
    );
    var prior = db.queryForList(
      "select * from idempotency_records where business_id=? and key=?",
      b,
      key
    );
    if (!prior.isEmpty()) {
      // Replays must not bypass device/branch checks inside the original action.
      // Every committed operation writes its actor and reference to the audit trail.
      String originalAction = switch (operation) {
        case "adjustment" -> "STOCK_ADJUSTED";
        case "transfer" -> "STOCK_TRANSFERRED";
        case "sale" -> "SALE_COMPLETED";
        case "purchase" -> "PURCHASE_CONFIRMED";
        case "supplier-payment" -> "SUPPLIER_PAID";
        case "customer-payment" -> "CUSTOMER_PAYMENT_RECEIVED";
        case "expense" -> "EXPENSE_RECORDED";
        case "return" -> "SALE_RETURNED";
        case "cash-adjustment" -> "CASH_ADJUSTED";
        default -> throw new IllegalArgumentException(
          "Unknown transaction operation"
        );
      };
      if (
        db.queryForObject(
          "select count(*) from audit_logs where business_id=? and actor_id=? and details->>'reference'=? and action=?",
          Integer.class,
          b,
          AuthController.actor().id(),
          key.toString(),
          originalAction
        ) == 0
      ) throw new ResponseStatusException(
        FORBIDDEN,
        "Only the original actor may replay this transaction."
      );
      if (
        !compatibleHashes.contains(prior.getFirst().get("request_hash"))
      ) throw new ResponseStatusException(
        CONFLICT,
        "Idempotency key was used for different data. Keep the original transaction unchanged."
      );
      try {
        return json.readValue(
          prior.getFirst().get("response").toString(),
          new TypeReference<Map<String, Object>>() {}
        );
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    }
    var result = action.get();
    try {
      db.update(
        "insert into idempotency_records(business_id,key,request_hash,response) values(?,?,?,?::jsonb)",
        b,
        key,
        hash,
        json.writeValueAsString(result)
      );
    } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
    return result;
  }

  Map<String, Object> product(UUID b, UUID id) {
    var rows = db.queryForList(
      "select * from products where business_id=? and id=? and archived=false for share",
      b,
      id
    );
    if (rows.isEmpty()) throw new ResponseStatusException(
      CONFLICT,
      "Product is archived or unavailable. Review the transaction."
    );
    return rows.getFirst();
  }

  Map<String, Object> stock(
    UUID b,
    UUID branch,
    UUID product,
    BigDecimal cost
  ) {
    db.update(
      "insert into inventory(business_id,branch_id,product_id,average_cost) values(?,?,?,?) on conflict do nothing",
      b,
      branch,
      product,
      cost
    );
    return db.queryForMap(
      "select * from inventory where business_id=? and branch_id=? and product_id=? for update",
      b,
      branch,
      product
    );
  }

  void move(
    UUID b,
    UUID branch,
    UUID product,
    BigDecimal delta,
    BigDecimal cost,
    String kind,
    UUID reference,
    String reason
  ) {
    if (delta.signum() == 0) throw new ResponseStatusException(
      BAD_REQUEST,
      "Stock movement must be non-zero."
    );
    var current = stock(b, branch, product, cost);
    BigDecimal qty = decimal(current.get("quantity")),
      oldCost = decimal(current.get("average_cost")),
      next = qty.add(delta);
    if (next.signum() < 0) throw new ResponseStatusException(
      CONFLICT,
      "Insufficient stock. Offline stock is provisional; review this sale before retrying."
    );
    BigDecimal avg =
      delta.signum() > 0
        ? qty
            .multiply(oldCost)
            .add(delta.multiply(cost))
            .divide(next, 4, RoundingMode.HALF_UP)
        : oldCost;
    db.update(
      "update inventory set quantity=?,average_cost=?,version=version+1 where business_id=? and branch_id=? and product_id=?",
      next,
      avg,
      b,
      branch,
      product
    );
    db.update(
      "insert into stock_movements(id,business_id,branch_id,product_id,quantity,unit_cost,kind,reference_id,reason,actor_id) values(?,?,?,?,?,?,?,?,?,?)",
      UUID.randomUUID(),
      b,
      branch,
      product,
      delta,
      cost,
      kind,
      reference,
      reason,
      AuthController.actor().id()
    );
  }

  void cash(
    UUID b,
    UUID branch,
    UUID ref,
    String kind,
    BigDecimal amount,
    String method
  ) {
    if (method.equals("CASH") && amount.signum() != 0) db.update(
      "insert into cash_movements(id,business_id,branch_id,reference_id,kind,amount,actor_id) values(?,?,?,?,?,?,?)",
      UUID.randomUUID(),
      b,
      branch,
      ref,
      kind,
      amount,
      AuthController.actor().id()
    );
  }

  void customer(UUID b, UUID id) {
    access.reference("customers", b, id);
    db.queryForList(
      "select id from customers where business_id=? and id=? for update",
      b,
      id
    );
  }

  BigDecimal debt(UUID b, UUID id) {
    return db.queryForObject(
      "select coalesce(sum(amount),0) from customer_ledger where business_id=? and customer_id=?",
      BigDecimal.class,
      b,
      id
    );
  }

  void customerEntry(
    UUID b,
    UUID branch,
    UUID customer,
    UUID ref,
    String kind,
    BigDecimal amount,
    String method
  ) {
    if (amount.signum() != 0) db.update(
      "insert into customer_ledger(id,business_id,customer_id,branch_id,reference_id,kind,amount,method) values(?,?,?,?,?,?,?,?)",
      UUID.randomUUID(),
      b,
      customer,
      branch,
      ref,
      kind,
      amount,
      method
    );
  }

  void supplierEntry(
    UUID b,
    UUID branch,
    UUID supplier,
    UUID ref,
    String kind,
    BigDecimal amount,
    String method
  ) {
    if (amount.signum() != 0) db.update(
      "insert into supplier_ledger(id,business_id,supplier_id,branch_id,reference_id,kind,amount,method) values(?,?,?,?,?,?,?,?)",
      UUID.randomUUID(),
      b,
      supplier,
      branch,
      ref,
      kind,
      amount,
      method
    );
  }

  public Map<String, Object> adjustment(UUID key, Adjustment input) {
    UUID b = access.stock();
    access.branch(b, input.branchId());
    return once(b, key, "adjustment", input, () -> {
      var p = product(b, input.productId());
      var current = stock(
        b,
        input.branchId(),
        input.productId(),
        decimal(p.get("purchase_price"))
      );
      BigDecimal cost =
        input.quantity().signum() < 0
          ? decimal(current.get("average_cost"))
          : input.unitCost();
      move(
        b,
        input.branchId(),
        input.productId(),
        input.quantity(),
        cost,
        "ADJUSTMENT",
        key,
        input.reason()
      );
      access.audit(b, "STOCK_ADJUSTED", key);
      return Map.of("id", key);
    });
  }

  public Map<String, Object> transfer(UUID key, Transfer input) {
    UUID b = access.tenant("OWNER");
    access.branch(b, input.sourceBranchId());
    access.branch(b, input.targetBranchId());
    if (
      input.sourceBranchId().equals(input.targetBranchId())
    ) throw new ResponseStatusException(
      BAD_REQUEST,
      "Select different branches."
    );
    return once(b, key, "transfer", input, () -> {
      var p = product(b, input.productId());
      List<UUID> branches = new ArrayList<>(
        List.of(input.sourceBranchId(), input.targetBranchId())
      );
      branches.sort(Comparator.naturalOrder());
      for (UUID branch : branches)
        stock(b, branch, input.productId(), decimal(p.get("purchase_price")));
      var source = stock(b, input.sourceBranchId(), input.productId(), ZERO);
      BigDecimal cost = decimal(source.get("average_cost"));
      move(
        b,
        input.sourceBranchId(),
        input.productId(),
        input.quantity().negate(),
        cost,
        "TRANSFER_OUT",
        key,
        "Branch transfer"
      );
      move(
        b,
        input.targetBranchId(),
        input.productId(),
        input.quantity(),
        cost,
        "TRANSFER_IN",
        key,
        "Branch transfer"
      );
      access.audit(b, "STOCK_TRANSFERRED", key);
      return Map.of("id", key);
    });
  }

  public Map<String, Object> sale(UUID key, Sale input) {
    UUID b = access.sell();
    access.branch(b, input.branchId());
    return once(b, key, "sale", input, () -> {
      if (
        db.queryForObject(
          "select count(*) from sync_devices where business_id=? and id=? and user_id=? and revoked=false",
          Integer.class,
          b,
          input.deviceId(),
          AuthController.actor().id()
        ) != 1
      ) throw new ResponseStatusException(
        CONFLICT,
        "Register this device before checkout."
      );
      if (input.customerId() != null) customer(b, input.customerId());
      var sorted = new ArrayList<>(input.items());
      sorted.sort(Comparator.comparing(SaleLine::productId));
      Set<UUID> seen = new HashSet<>();
      List<Map<String, Object>> lines = new ArrayList<>();
      BigDecimal sub = ZERO,
        discount = ZERO,
        tax = ZERO,
        total = ZERO,
        cogs = ZERO;
      for (SaleLine item : sorted) {
        if (!seen.add(item.productId())) throw new ResponseStatusException(
          BAD_REQUEST,
          "Combine duplicate product lines."
        );
        var p = product(b, item.productId());
        BigDecimal price = decimal(p.get("selling_price")),
          rate = decimal(p.get("tax_rate"));
        if (
          price.compareTo(item.expectedPrice()) != 0 ||
          rate.compareTo(item.expectedTaxRate()) != 0
        ) throw new ResponseStatusException(
          CONFLICT,
          "Product pricing changed. Review the provisional invoice; financial records were not overwritten."
        );
        var inv = stock(
          b,
          input.branchId(),
          item.productId(),
          decimal(p.get("purchase_price"))
        );
        BigDecimal cost = decimal(inv.get("average_cost"));
        var l = line(item.quantity(), price, cost, item.discount(), rate);
        var row = new LinkedHashMap<String, Object>();
        row.put("id", UUID.randomUUID());
        row.put("product_id", item.productId());
        row.put("name", p.get("name"));
        row.put("unit", p.get("unit"));
        row.put("quantity", item.quantity());
        row.put("unit_price", price);
        row.put("unit_cost", cost);
        row.put("subtotal", l.subtotal());
        row.put("discount", l.discount());
        row.put("tax", l.tax());
        row.put("total", l.total());
        row.put("cogs", l.cogs());
        lines.add(row);
        sub = sub.add(l.subtotal());
        discount = discount.add(l.discount());
        tax = tax.add(l.tax());
        total = total.add(l.total());
        cogs = cogs.add(l.cogs());
      }
      BigDecimal paid = input
          .payments()
          .stream()
          .map(Tender::amount)
          .reduce(ZERO, BigDecimal::add),
        outstanding = total.subtract(paid);
      if (outstanding.signum() < 0) throw new ResponseStatusException(
        BAD_REQUEST,
        "Payment exceeds invoice total. Record only the amount received toward the invoice."
      );
      if (outstanding.signum() > 0) {
        if (input.customerId() == null) throw new ResponseStatusException(
          BAD_REQUEST,
          "Select a customer for a credit sale."
        );
        BigDecimal limit = db.queryForObject(
          "select credit_limit from customers where business_id=? and id=?",
          BigDecimal.class,
          b,
          input.customerId()
        );
        if (
          debt(b, input.customerId()).add(outstanding).compareTo(limit) > 0
        ) throw new ResponseStatusException(
          CONFLICT,
          "Customer credit limit would be exceeded."
        );
      }
      String invoice =
        "SD-" +
        LocalDate.now(ZoneOffset.UTC).toString().replace("-", "") +
        "-" +
        db.queryForObject("select nextval('invoice_sequence')", Long.class);
      db.update(
        "insert into sales(id,business_id,branch_id,customer_id,invoice_number,subtotal,discount,tax,total,cogs,paid,actor_id,device_id,occurred_at) values(?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
        key,
        b,
        input.branchId(),
        input.customerId(),
        invoice,
        sub,
        discount,
        tax,
        total,
        cogs,
        paid,
        AuthController.actor().id(),
        input.deviceId(),
        java.sql.Timestamp.from(input.occurredAt())
      );
      for (var row : lines) {
        db.update(
          "insert into sale_items(id,business_id,sale_id,product_id,name,unit,quantity,unit_price,unit_cost,subtotal,discount,tax,total,cogs) values(?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
          row.get("id"),
          b,
          key,
          row.get("product_id"),
          row.get("name"),
          row.get("unit"),
          row.get("quantity"),
          row.get("unit_price"),
          row.get("unit_cost"),
          row.get("subtotal"),
          row.get("discount"),
          row.get("tax"),
          row.get("total"),
          row.get("cogs")
        );
        move(
          b,
          input.branchId(),
          (UUID) row.get("product_id"),
          decimal(row.get("quantity")).negate(),
          decimal(row.get("unit_cost")),
          "SALE",
          key,
          invoice
        );
      }
      for (Tender t : input.payments()) {
        db.update(
          "insert into payments(id,business_id,sale_id,method,amount) values(?,?,?,?,?)",
          UUID.randomUUID(),
          b,
          key,
          t.method(),
          t.amount()
        );
        cash(b, input.branchId(), key, "SALE", t.amount(), t.method());
      }
      if (input.customerId() != null) customerEntry(
        b,
        input.branchId(),
        input.customerId(),
        key,
        "SALE_CREDIT",
        outstanding,
        null
      );
      db.update(
        "update sync_devices set last_seen_at=now() where business_id=? and id=?",
        b,
        input.deviceId()
      );
      access.audit(b, "SALE_COMPLETED", key);
      lines.forEach(row -> {
        row.remove("unit_cost");
        row.remove("cogs");
      });
      return Map.of(
        "id",
        key,
        "invoice_number",
        invoice,
        "total",
        total,
        "paid",
        paid,
        "outstanding",
        outstanding,
        "subtotal",
        sub,
        "discount",
        discount,
        "tax",
        tax,
        "items",
        lines
      );
    });
  }

  public Map<String, Object> purchase(UUID key, Purchase input) {
    UUID b = access.stock();
    access.branch(b, input.branchId());
    access.reference("suppliers", b, input.supplierId());
    return once(b, key, "purchase", input, () -> {
      db.queryForList(
        "select id from suppliers where business_id=? and id=? for update",
        b,
        input.supplierId()
      );
      var sorted = new ArrayList<>(input.items());
      sorted.sort(Comparator.comparing(PurchaseLine::productId));
      Set<UUID> seen = new HashSet<>();
      BigDecimal total = ZERO;
      for (var line : sorted) {
        if (!seen.add(line.productId())) throw new ResponseStatusException(
          BAD_REQUEST,
          "Duplicate purchase item."
        );
        product(b, line.productId());
        total = total.add(money(line.quantity().multiply(line.unitCost())));
      }
      if (
        input.paid().compareTo(total) > 0 || total.signum() <= 0
      ) throw new ResponseStatusException(
        BAD_REQUEST,
        "Invalid purchase payment."
      );
      db.update(
        "insert into purchases(id,business_id,branch_id,supplier_id,invoice_number,total,paid,actor_id,method) values(?,?,?,?,?,?,?,?,?)",
        key,
        b,
        input.branchId(),
        input.supplierId(),
        input.invoiceNumber(),
        total,
        input.paid(),
        AuthController.actor().id(),
        input.method()
      );
      for (var item : sorted) {
        db.update(
          "insert into purchase_items(id,business_id,purchase_id,product_id,quantity,unit_cost,total) values(?,?,?,?,?,?,?)",
          UUID.randomUUID(),
          b,
          key,
          item.productId(),
          item.quantity(),
          item.unitCost(),
          money(item.quantity().multiply(item.unitCost()))
        );
        move(
          b,
          input.branchId(),
          item.productId(),
          item.quantity(),
          item.unitCost(),
          "PURCHASE",
          key,
          input.invoiceNumber()
        );
      }
      supplierEntry(
        b,
        input.branchId(),
        input.supplierId(),
        key,
        "PURCHASE_CREDIT",
        total.subtract(input.paid()),
        null
      );
      cash(
        b,
        input.branchId(),
        key,
        "PURCHASE",
        input.paid().negate(),
        input.method()
      );
      access.audit(b, "PURCHASE_CONFIRMED", key);
      return Map.of("id", key, "total", total);
    });
  }

  public Map<String, Object> partyPayment(
    UUID key,
    UUID id,
    PartyPayment input,
    boolean supplier
  ) {
    UUID b = access.finance();
    access.branch(b, input.branchId());
    return once(
      b,
      key,
      supplier ? "supplier-payment" : "customer-payment",
      Map.of("id", id, "payment", input),
      () -> {
        BigDecimal balance;
        if (supplier) {
          access.reference("suppliers", b, id);
          db.queryForList(
            "select id from suppliers where business_id=? and id=? for update",
            b,
            id
          );
          balance = db.queryForObject(
            "select coalesce(sum(amount),0) from supplier_ledger where business_id=? and supplier_id=?",
            BigDecimal.class,
            b,
            id
          );
        } else {
          customer(b, id);
          balance = debt(b, id);
        }
        if (
          input.amount().compareTo(balance) > 0
        ) throw new ResponseStatusException(
          CONFLICT,
          "Payment exceeds the outstanding balance."
        );
        if (supplier) supplierEntry(
          b,
          input.branchId(),
          id,
          key,
          "PAYMENT",
          input.amount().negate(),
          input.method()
        );
        else customerEntry(
          b,
          input.branchId(),
          id,
          key,
          "PAYMENT",
          input.amount().negate(),
          input.method()
        );
        cash(
          b,
          input.branchId(),
          key,
          supplier ? "SUPPLIER_PAYMENT" : "CUSTOMER_PAYMENT",
          supplier ? input.amount().negate() : input.amount(),
          input.method()
        );
        access.audit(
          b,
          supplier ? "SUPPLIER_PAID" : "CUSTOMER_PAYMENT_RECEIVED",
          key
        );
        return Map.of("id", key, "balance", balance.subtract(input.amount()));
      }
    );
  }

  public Map<String, Object> expense(UUID key, Expense input) {
    UUID b = access.finance();
    access.branch(b, input.branchId());
    return once(b, key, "expense", input, () -> {
      db.update(
        "insert into expenses(id,business_id,branch_id,category,note,amount,method,expense_date,actor_id) values(?,?,?,?,?,?,?,?,?)",
        key,
        b,
        input.branchId(),
        input.category(),
        input.note(),
        input.amount(),
        input.method(),
        input.expenseDate(),
        AuthController.actor().id()
      );
      cash(
        b,
        input.branchId(),
        key,
        "EXPENSE",
        input.amount().negate(),
        input.method()
      );
      access.audit(b, "EXPENSE_RECORDED", key);
      return Map.of("id", key);
    });
  }

  public Map<String, Object> refund(UUID key, Refund input) {
    UUID b = access.manage();
    return once(b, key, "return", input, () -> {
      access.reference("sales", b, input.saleId());
      var sale = db.queryForMap(
        "select * from sales where business_id=? and id=? for update",
        b,
        input.saleId()
      );
      UUID branch = (UUID) sale.get("branch_id");
      access.branch(b, branch);
      UUID customer = (UUID) sale.get("customer_id");
      if (customer != null) customer(b, customer);
      BigDecimal total = ZERO,
        cogs = ZERO;
      Set<UUID> seen = new HashSet<>();
      List<Map<String, Object>> lines = new ArrayList<>();
      var sorted = new ArrayList<>(input.items());
      sorted.sort(Comparator.comparing(ReturnLine::saleItemId));
      for (var item : sorted) {
        if (!seen.add(item.saleItemId())) throw new ResponseStatusException(
          BAD_REQUEST,
          "Duplicate return item."
        );
        var found = db.queryForList(
          "select * from sale_items where business_id=? and sale_id=? and id=?",
          b,
          input.saleId(),
          item.saleItemId()
        );
        if (found.isEmpty()) throw new ResponseStatusException(
          NOT_FOUND,
          "Invoice item not found."
        );
        var line = found.getFirst();
        BigDecimal quantity = decimal(line.get("quantity"));
        BigDecimal returned = db.queryForObject(
          "select coalesce(sum(quantity),0) from return_items where business_id=? and sale_item_id=?",
          BigDecimal.class,
          b,
          item.saleItemId()
        );
        if (
          returned.add(item.quantity()).compareTo(quantity) > 0
        ) throw new ResponseStatusException(
          CONFLICT,
          "Return exceeds remaining returnable quantity."
        );
        BigDecimal amount = proportional(
            decimal(line.get("total")),
            item.quantity(),
            quantity,
            returned
          ),
          cost = item.restock()
            ? proportional(
                decimal(line.get("cogs")),
                item.quantity(),
                quantity,
                returned
              )
            : ZERO;
        total = total.add(amount);
        cogs = cogs.add(cost);
        Map<String, Object> row = new HashMap<>();
        row.put("item", item);
        row.put("line", line);
        row.put("total", amount);
        row.put("cogs", cost);
        lines.add(row);
      }
      BigDecimal earlierCredit = db.queryForObject(
        "select coalesce(sum(total-refund),0) from returns where business_id=? and sale_id=?",
        BigDecimal.class,
        b,
        input.saleId()
      );
      BigDecimal unpaid = decimal(sale.get("total"))
        .subtract(decimal(sale.get("paid")))
        .subtract(earlierCredit)
        .max(ZERO);
      // Subsequent customer payments reduce debt without mutating the original sale.
      // Never reverse credit that has already been collected. Customer row is locked.
      if (customer != null) unpaid = unpaid.min(debt(b, customer).max(ZERO));
      BigDecimal credit = total.min(unpaid),
        refund = total.subtract(credit);
      db.update(
        "insert into returns(id,business_id,sale_id,branch_id,reason,total,cogs,refund,method,actor_id) values(?,?,?,?,?,?,?,?,?,?)",
        key,
        b,
        input.saleId(),
        branch,
        input.reason(),
        total,
        cogs,
        refund,
        input.method(),
        AuthController.actor().id()
      );
      // Every return is a reversal; the original sale and its payments remain immutable.
      for (var row : lines) {
        var item = (ReturnLine) row.get("item");
        @SuppressWarnings("unchecked")
        var line = (Map<String, Object>) row.get("line");
        db.update(
          "insert into return_items(id,business_id,return_id,sale_item_id,quantity,total,cogs,restock) values(?,?,?,?,?,?,?,?)",
          UUID.randomUUID(),
          b,
          key,
          item.saleItemId(),
          item.quantity(),
          row.get("total"),
          row.get("cogs"),
          item.restock()
        );
        if (item.restock()) move(
          b,
          branch,
          (UUID) line.get("product_id"),
          item.quantity(),
          decimal(line.get("unit_cost")),
          "RETURN",
          key,
          input.reason()
        );
      }
      if (customer != null) customerEntry(
        b,
        branch,
        customer,
        key,
        "RETURN_CREDIT",
        credit.negate(),
        null
      );
      cash(b, branch, key, "REFUND", refund.negate(), input.method());
      access.audit(b, "SALE_RETURNED", key);
      return Map.of(
        "id",
        key,
        "total",
        total,
        "refund",
        refund,
        "creditReversed",
        credit
      );
    });
  }
}
