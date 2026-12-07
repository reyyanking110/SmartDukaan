package com.smartdukaan.pos;

import static com.smartdukaan.pos.RetailCommands.*;
import static org.springframework.http.HttpStatus.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
class RetailController {

  final JdbcTemplate db;
  final RetailAccess access;
  final RetailService service;

  RetailController(
    JdbcTemplate db,
    RetailAccess access,
    RetailService service
  ) {
    this.db = db;
    this.access = access;
    this.service = service;
  }

  record Party(
    @NotBlank @Size(max = 140) String name,
    @NotNull @Size(max = 40) String phone,
    @NotNull
    @DecimalMin("0")
    @Digits(integer = 12, fraction = 2)
    BigDecimal creditLimit
  ) {}

  record Cash(
    @NotNull UUID branchId,
    @NotNull @Digits(integer = 12, fraction = 2) BigDecimal amount,
    @NotBlank @Size(max = 240) String reason
  ) {}

  @PostMapping("/inventory/adjustments")
  Map<String, Object> adjustment(
    @RequestHeader("Idempotency-Key") UUID key,
    @Valid @RequestBody Adjustment input
  ) {
    return service.adjustment(key, input);
  }

  @PostMapping("/stock-transfers")
  Map<String, Object> transfer(
    @RequestHeader("Idempotency-Key") UUID key,
    @Valid @RequestBody Transfer input
  ) {
    return service.transfer(key, input);
  }

  @PostMapping({ "/sales", "/sync/sales" })
  Map<String, Object> sale(
    @RequestHeader("Idempotency-Key") UUID key,
    @Valid @RequestBody Sale input
  ) {
    return service.sale(key, input);
  }

  @PostMapping("/purchases")
  Map<String, Object> purchase(
    @RequestHeader("Idempotency-Key") UUID key,
    @Valid @RequestBody Purchase input
  ) {
    return service.purchase(key, input);
  }

  @PostMapping("/returns")
  Map<String, Object> refund(
    @RequestHeader("Idempotency-Key") UUID key,
    @Valid @RequestBody Refund input
  ) {
    return service.refund(key, input);
  }

  @PostMapping("/expenses")
  Map<String, Object> expense(
    @RequestHeader("Idempotency-Key") UUID key,
    @Valid @RequestBody Expense input
  ) {
    return service.expense(key, input);
  }

  @PostMapping("/customers/{id}/payments")
  Map<String, Object> customerPayment(
    @PathVariable UUID id,
    @RequestHeader("Idempotency-Key") UUID key,
    @Valid @RequestBody PartyPayment input
  ) {
    return service.partyPayment(key, id, input, false);
  }

  @PostMapping("/suppliers/{id}/payments")
  Map<String, Object> supplierPayment(
    @PathVariable UUID id,
    @RequestHeader("Idempotency-Key") UUID key,
    @Valid @RequestBody PartyPayment input
  ) {
    return service.partyPayment(key, id, input, true);
  }

  @PostMapping("/cash-movements")
  @Transactional
  Map<String, Object> cash(
    @RequestHeader("Idempotency-Key") UUID key,
    @Valid @RequestBody Cash input
  ) {
    UUID b = access.finance();
    access.branch(b, input.branchId());
    return service.once(b, key, "cash-adjustment", input, () -> {
      if (input.amount().signum() == 0) throw new ResponseStatusException(
        BAD_REQUEST,
        "Cash movement cannot be zero."
      );
      service.cash(
        b,
        input.branchId(),
        key,
        "OWNER_FUNDS",
        input.amount(),
        "CASH"
      );
      db.update(
        "insert into audit_logs(id,actor_id,business_id,action,details) values(?,?,?,'CASH_ADJUSTED',jsonb_build_object('reference',?::text,'reason',?::text))",
        UUID.randomUUID(),
        AuthController.actor().id(),
        b,
        key.toString(),
        input.reason()
      );
      return Map.of("id", key);
    });
  }

  @GetMapping({ "/customers", "/suppliers" })
  List<Map<String, Object>> parties(
    jakarta.servlet.http.HttpServletRequest req,
    @RequestParam(defaultValue = "") String search
  ) {
    UUID b = access.tenant(
      "OWNER",
      "MANAGER",
      "ACCOUNTANT",
      "CASHIER",
      "INVENTORY"
    );
    boolean supplier = req.getRequestURI().endsWith("suppliers");
    if (supplier) access.tenant("OWNER", "MANAGER", "ACCOUNTANT", "INVENTORY");
    String table = supplier ? "suppliers" : "customers",
      ledger = supplier ? "supplier_ledger" : "customer_ledger",
      field = supplier ? "supplier_id" : "customer_id";
    if (search.length() > 140) throw new ResponseStatusException(
      BAD_REQUEST,
      "Search too long."
    );
    return db.queryForList(
      "select p.*,coalesce((select sum(amount) from " +
        ledger +
        " l where l.business_id=p.business_id and l." +
        field +
        "=p.id),0) as balance from " +
        table +
        " p where p.business_id=? and (strpos(lower(p.name),lower(?))>0 or strpos(p.phone,?)>0) order by p.name limit 500",
      b,
      search,
      search
    );
  }

  @PostMapping({ "/customers", "/suppliers" })
  @ResponseStatus(CREATED)
  @Transactional
  Map<String, Object> party(
    @Valid @RequestBody Party input,
    jakarta.servlet.http.HttpServletRequest req
  ) {
    boolean supplier = req.getRequestURI().endsWith("suppliers");
    UUID b = supplier
      ? access.stock()
      : access.tenant("OWNER", "MANAGER", "ACCOUNTANT", "CASHIER");
    if (
      !supplier &&
      AuthController.actor().role().equals("CASHIER") &&
      input.creditLimit().signum() != 0
    ) throw new ResponseStatusException(
      FORBIDDEN,
      "A manager or finance user must approve customer credit limits."
    );
    UUID id = UUID.randomUUID();
    if (supplier) db.update(
      "insert into suppliers(id,business_id,name,phone) values(?,?,?,?)",
      id,
      b,
      input.name().trim(),
      input.phone()
    );
    else db.update(
      "insert into customers(id,business_id,name,phone,credit_limit) values(?,?,?,?,?)",
      id,
      b,
      input.name().trim(),
      input.phone(),
      input.creditLimit()
    );
    access.audit(b, supplier ? "SUPPLIER_CREATED" : "CUSTOMER_CREATED", id);
    return Map.of("id", id);
  }

  @PutMapping({ "/customers/{id}", "/suppliers/{id}" })
  @Transactional
  void editParty(
    @PathVariable UUID id,
    @Valid @RequestBody Party input,
    jakarta.servlet.http.HttpServletRequest req
  ) {
    UUID b = access.manage();
    boolean supplier = req.getRequestURI().contains("/suppliers/");
    access.reference(supplier ? "suppliers" : "customers", b, id);
    if (supplier) db.update(
      "update suppliers set name=?,phone=? where business_id=? and id=?",
      input.name().trim(),
      input.phone(),
      b,
      id
    );
    else db.update(
      "update customers set name=?,phone=?,credit_limit=? where business_id=? and id=?",
      input.name().trim(),
      input.phone(),
      input.creditLimit(),
      b,
      id
    );
    access.audit(b, "PARTY_UPDATED", id);
  }

  @GetMapping({ "/customers/{id}/ledger", "/suppliers/{id}/ledger" })
  List<Map<String, Object>> ledger(
    @PathVariable UUID id,
    jakarta.servlet.http.HttpServletRequest req
  ) {
    UUID b = access.finance();
    boolean supplier = req.getRequestURI().contains("/suppliers/");
    String table = supplier ? "supplier_ledger" : "customer_ledger",
      field = supplier ? "supplier_id" : "customer_id";
    access.reference(supplier ? "suppliers" : "customers", b, id);
    return db.queryForList(
      "select id,reference_id,kind,amount,method,created_at,sum(amount) over(order by created_at,id) as running_balance from " +
        table +
        " where business_id=? and " +
        field +
        "=? order by created_at,id",
      b,
      id
    );
  }

  @GetMapping("/stock-movements")
  List<Map<String, Object>> movements(
    @RequestParam UUID branchId,
    @RequestParam(defaultValue = "1") int page
  ) {
    UUID b = access.stock();
    access.branch(b, branchId);
    page(page);
    return db.queryForList(
      "select m.*,p.name from stock_movements m join products p on p.business_id=m.business_id and p.id=m.product_id where m.business_id=? and m.branch_id=? order by m.created_at desc,m.id limit 100 offset ?",
      b,
      branchId,
      (page - 1) * 100
    );
  }

  static void page(int page) {
    if (page < 1 || page > 100000) throw new ResponseStatusException(
      BAD_REQUEST,
      "Invalid page."
    );
  }

  @GetMapping("/sales")
  List<Map<String, Object>> sales(
    @RequestParam UUID branchId,
    @RequestParam(defaultValue = "") String search,
    @RequestParam(defaultValue = "1") int page
  ) {
    UUID b = access.tenant("OWNER", "MANAGER", "CASHIER", "ACCOUNTANT");
    access.branch(b, branchId);
    page(page);
    return db.queryForList(
      "select id,invoice_number,total,paid,occurred_at,created_at from sales where business_id=? and branch_id=? and strpos(lower(invoice_number),lower(?))>0 order by created_at desc,id limit 100 offset ?",
      b,
      branchId,
      search,
      (page - 1) * 100
    );
  }

  @GetMapping("/sales/{id}")
  Map<String, Object> invoice(@PathVariable UUID id) {
    UUID b = access.tenant("OWNER", "MANAGER", "CASHIER", "ACCOUNTANT");
    access.reference("sales", b, id);
    var sale = db.queryForMap(
      "select s.*,u.name as cashier,b.name as branch_name,bu.name as business_name,bu.contact,c.name as customer_name from sales s join users u on u.id=s.actor_id join branches b on b.id=s.branch_id join businesses bu on bu.id=s.business_id left join customers c on c.id=s.customer_id where s.business_id=? and s.id=?",
      b,
      id
    );
    access.branch(b, (UUID) sale.get("branch_id"));
    var items = db.queryForList(
      "select i.*,(select coalesce(sum(r.quantity),0) from return_items r where r.business_id=i.business_id and r.sale_item_id=i.id) as returned_quantity from sale_items i where i.business_id=? and i.sale_id=? order by i.name",
      b,
      id
    );
    if (AuthController.actor().role().equals("CASHIER")) {
      sale.remove("cogs");
      items.forEach(i -> {
        i.remove("cogs");
        i.remove("unit_cost");
      });
    }
    sale.put("items", items);
    sale.put(
      "payments",
      db.queryForList(
        "select method,amount from payments where business_id=? and sale_id=?",
        b,
        id
      )
    );
    sale.put(
      "returns",
      db.queryForList(
        "select id,reason,total,refund,method,created_at from returns where business_id=? and sale_id=? order by created_at",
        b,
        id
      )
    );
    return sale;
  }

  @GetMapping("/purchases")
  List<Map<String, Object>> purchases(
    @RequestParam UUID branchId,
    @RequestParam(defaultValue = "1") int page
  ) {
    UUID b = access.tenant("OWNER", "MANAGER", "INVENTORY", "ACCOUNTANT");
    access.branch(b, branchId);
    page(page);
    return db.queryForList(
      "select p.*,s.name as supplier_name from purchases p join suppliers s on s.id=p.supplier_id where p.business_id=? and p.branch_id=? order by p.created_at desc,p.id limit 100 offset ?",
      b,
      branchId,
      (page - 1) * 100
    );
  }

  @GetMapping("/expenses")
  List<Map<String, Object>> expenses(
    @RequestParam UUID branchId,
    @RequestParam(defaultValue = "1") int page
  ) {
    UUID b = access.finance();
    access.branch(b, branchId);
    page(page);
    return db.queryForList(
      "select * from expenses where business_id=? and branch_id=? order by expense_date desc,id limit 100 offset ?",
      b,
      branchId,
      (page - 1) * 100
    );
  }

  @GetMapping("/cash-movements")
  List<Map<String, Object>> cashMovements(
    @RequestParam UUID branchId,
    @RequestParam(defaultValue = "1") int page
  ) {
    UUID b = access.finance();
    access.branch(b, branchId);
    page(page);
    return db.queryForList(
      "select * from cash_movements where business_id=? and branch_id=? order by created_at desc,id limit 100 offset ?",
      b,
      branchId,
      (page - 1) * 100
    );
  }

  @GetMapping("/reports/summary")
  Map<String, Object> report(
    @RequestParam UUID branchId,
    @RequestParam LocalDate from,
    @RequestParam LocalDate to
  ) {
    UUID b = access.finance();
    access.branch(b, branchId);
    if (
      from.isAfter(to) || from.plusYears(2).isBefore(to)
    ) throw new ResponseStatusException(
      BAD_REQUEST,
      "Choose a range of no more than two years."
    );
    Instant start = from.atStartOfDay(ZoneOffset.UTC).toInstant(),
      end = to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    var a = java.sql.Timestamp.from(start);
    var z = java.sql.Timestamp.from(end);
    var result = db.queryForMap(
      "select coalesce(sum(total),0) as sales,coalesce(sum(tax),0) as sales_tax,coalesce(sum(cogs),0) as cogs,count(*) as transactions,coalesce(sum(paid),0) as sale_payments from sales where business_id=? and branch_id=? and occurred_at>=? and occurred_at<?",
      b,
      branchId,
      a,
      z
    );
    var returns = db.queryForMap(
      "select coalesce(sum(total),0) as returned,coalesce(sum(cogs),0) as reversed_cogs from returns where business_id=? and branch_id=? and created_at>=? and created_at<?",
      b,
      branchId,
      a,
      z
    );
    result.putAll(returns);
    // Tax collected is a liability, not revenue. Cumulative rounding makes
    // fractional returns reverse exactly the original line tax on the final return.
    BigDecimal returnedTax = db.queryForObject(
      "select coalesce(sum(round(tax*cumulative/quantity,2)-round(tax*(cumulative-returned_quantity)/quantity,2)),0) from (" +
        "select si.tax,si.quantity,ri.quantity as returned_quantity,r.created_at," +
        "sum(ri.quantity) over(partition by ri.sale_item_id order by r.created_at,r.id rows unbounded preceding) as cumulative " +
        "from return_items ri join returns r on r.business_id=ri.business_id and r.id=ri.return_id " +
        "join sale_items si on si.business_id=ri.business_id and si.id=ri.sale_item_id " +
        "where r.business_id=? and r.branch_id=?) reversals where created_at>=? and created_at<?",
      BigDecimal.class,
      b,
      branchId,
      a,
      z
    );
    result.put("returned_tax", returnedTax);

    BigDecimal expenses = db.queryForObject(
        "select coalesce(sum(amount),0) from expenses where business_id=? and branch_id=? and expense_date>=? and expense_date<=?",
        BigDecimal.class,
        b,
        branchId,
        from,
        to
      ),
      shrinkage = db.queryForObject(
        "select coalesce(-sum(quantity*unit_cost),0) from stock_movements where business_id=? and branch_id=? and kind='ADJUSTMENT' and quantity<0 and created_at>=? and created_at<?",
        BigDecimal.class,
        b,
        branchId,
        a,
        z
      );
    BigDecimal netSales = Amounts.decimal(result.get("sales"))
        .subtract(Amounts.decimal(result.get("returned")))
        .subtract(Amounts.decimal(result.get("sales_tax")))
        .add(returnedTax),
      netCogs = Amounts.decimal(result.get("cogs")).subtract(
        Amounts.decimal(result.get("reversed_cogs"))
      ),
      gross = netSales.subtract(netCogs);
    result.put("net_sales", netSales);
    result.put("gross_profit", gross);
    result.put("expenses", expenses);
    result.put("stock_loss", Amounts.money(shrinkage));
    result.put(
      "net_operating_result",
      gross.subtract(expenses).subtract(Amounts.money(shrinkage))
    );
    result.put(
      "inventory_valuation",
      db.queryForObject(
        "select coalesce(sum(quantity*average_cost),0) from inventory where business_id=? and branch_id=?",
        BigDecimal.class,
        b,
        branchId
      )
    );
    result.put(
      "cash_in_hand",
      db.queryForObject(
        "select coalesce(sum(amount),0) from cash_movements where business_id=? and branch_id=?",
        BigDecimal.class,
        b,
        branchId
      )
    );
    result.put(
      "customer_outstanding",
      db.queryForObject(
        "select coalesce(sum(amount),0) from customer_ledger where business_id=?",
        BigDecimal.class,
        b
      )
    );
    result.put(
      "supplier_outstanding",
      db.queryForObject(
        "select coalesce(sum(amount),0) from supplier_ledger where business_id=?",
        BigDecimal.class,
        b
      )
    );
    result.put(
      "purchases",
      db.queryForObject(
        "select coalesce(sum(total),0) from purchases where business_id=? and branch_id=? and created_at>=? and created_at<?",
        BigDecimal.class,
        b,
        branchId,
        a,
        z
      )
    );
    result.put(
      "low_stock",
      db.queryForObject(
        "select count(*) from products p left join inventory i on i.business_id=p.business_id and i.product_id=p.id and i.branch_id=? where p.business_id=? and p.archived=false and coalesce(i.quantity,0)<=p.minimum_stock",
        Long.class,
        branchId,
        b
      )
    );
    result.put(
      "daily",
      db.queryForList(
        "select (occurred_at at time zone 'UTC')::date as day,sum(total) as sales from sales where business_id=? and branch_id=? and occurred_at>=? and occurred_at<? group by day order by day",
        b,
        branchId,
        a,
        z
      )
    );
    result.put(
      "best_sellers",
      db.queryForList(
        "select i.product_id,i.name,sum(i.quantity) as quantity,sum(i.total) as sales from sale_items i join sales s on s.id=i.sale_id where s.business_id=? and s.branch_id=? and s.occurred_at>=? and s.occurred_at<? group by i.product_id,i.name order by sales desc limit 8",
        b,
        branchId,
        a,
        z
      )
    );
    return result;
  }
}
