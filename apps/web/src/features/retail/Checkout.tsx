import {
  lazy,
  Suspense,
  useCallback,
  useEffect,
  useRef,
  useState,
} from "react";
import { AnimatePresence, motion } from "framer-motion";
import {
  Barcode,
  Camera,
  Minus,
  Plus,
  Search,
  ShoppingBag,
  Trash2,
} from "lucide-react";
import Decimal from "decimal.js";
import type { User } from "../../api";
import { ApiError, money } from "../../api";
import { Alert, Empty, Spinner } from "../../components/ui";
import type { Product, CartLine, Party, Receipt, SaleRequest } from "./model";
import { cartTotals, lineTotal, provisionalReceipt } from "./model";
import {
  cache,
  cached,
  deviceId,
  enqueue,
  hasRegisteredDevice,
  queueFor,
  registerDevice,
  scopeFor,
  synchronize,
} from "./offline";
const Scanner = lazy(() =>
  import("./Scanner").then((m) => ({ default: m.Scanner })),
);
import type { Notice } from "../../types";
export function Checkout({
  user,
  branchId,
  businessName,
  products,
  customers,
  notify,
  receipt,
  refresh,
}: {
  user: User;
  branchId: string;
  businessName: string;
  products: Product[];
  customers: Party[];
  notify: (n: Notice) => void;
  receipt: (r: Receipt) => void;
  refresh: () => void;
}) {
  const [cart, setCart] = useState<CartLine[]>([]),
    [search, setSearch] = useState(""),
    [customer, setCustomer] = useState(""),
    [payments, setPayments] = useState([{ method: "CASH", amount: "" }]),
    [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [camera, setCamera] = useState(false),
    [ready, setReady] = useState(false);
  const searchRef = useRef<HTMLInputElement>(null),
    scope = scopeFor(user, branchId);
  useEffect(() => {
    let alive = true;
    cached<CartLine[]>(`cart:${scope}`).then((c) => {
      if (alive) {
        setCart(c || []);
        setReady(true);
      }
    });
    return () => {
      alive = false;
      setReady(false);
    };
  }, [scope]);
  useEffect(() => {
    if (ready)
      void cache(`cart:${scope}`, cart).catch(() =>
        notify({
          message: "Cart could not be saved locally. Do not close this tab.",
          error: true,
        }),
      );
  }, [cart, scope, ready, notify]);
  let totals: ReturnType<typeof cartTotals> | null = null;
  try {
    totals = cartTotals(cart);
  } catch {
    /* validation is displayed below the cart */
  }
  const filtered = products.filter((p) =>
    `${p.name} ${p.sku} ${p.barcode || ""}`
      .toLowerCase()
      .includes(search.toLowerCase()),
  );
  const closeCamera = useCallback(() => setCamera(false), []);
  function add(p: Product) {
    setCart((lines) => {
      const existing = lines.find((l) => l.product.id === p.id);
      return existing
        ? lines.map((l) =>
            l.product.id === p.id
              ? {
                  ...l,
                  quantity: new Decimal(l.quantity || 0).plus(1).toString(),
                }
              : l,
          )
        : [...lines, { product: p, quantity: "1", discount: "0" }];
    });
    setSearch("");
    searchRef.current?.focus();
  }
  async function scan(value: string) {
    const exact = products.find((p) => p.barcode === value || p.sku === value);
    if (exact) {
      add(exact);
      setCamera(false);
      return;
    }
    setError(
      "Code is not in the cached selection. Search the catalog and cache this product before billing.",
    );
    setCamera(false);
  }
  function change(id: string, field: "quantity" | "discount", value: string) {
    setCart((lines) =>
      lines.map((l) => (l.product.id === id ? { ...l, [field]: value } : l)),
    );
  }
  async function complete() {
    if (!totals || !cart.length) return;
    setBusy(true);
    setError("");
    try {
      let device = await deviceId(user);
      if (navigator.onLine) {
        try {
          device = await registerDevice(user);
        } catch (e) {
          if (!(
            e instanceof ApiError &&
            (e.status === 0 || e.status >= 500) &&
            (await hasRegisteredDevice(user))
          ))
            throw e;
        }
      } else if (!(await hasRegisteredDevice(user)))
        throw new Error(
          "This device has not been registered online. Connect once before offline billing.",
        );
      const tender = payments
        .filter((p) => p.amount !== "" && new Decimal(p.amount).gt(0))
        .map((p) => ({
          method: p.method,
          amount: new Decimal(p.amount).toFixed(2),
        }));
      const paid = tender.reduce((s, p) => s.plus(p.amount), new Decimal(0));
      if (paid.gt(totals.total))
        throw new Error(
          "Payment exceeds the total. Enter the amount applied to this invoice, not the cash tendered.",
        );
      if (paid.lt(totals.total) && !customer)
        throw new Error(
          "Select a customer to record the unpaid amount as udhaar.",
        );
      const request: SaleRequest = {
        branchId,
        customerId: customer || null,
        deviceId: device,
        occurredAt: new Date().toISOString(),
        items: cart.map((l) => ({
          productId: l.product.id,
          quantity: l.quantity,
          discount: l.discount,
          expectedPrice: new Decimal(l.product.selling_price).toFixed(2),
          expectedTaxRate: String(l.product.tax_rate),
        })),
        payments: tender,
      };
      const id = crypto.randomUUID(),
        provisional = provisionalReceipt(
          id,
          request,
          cart,
          businessName,
          user.name,
        );
      await enqueue(
        {
          id,
          scope,
          businessId: user.businessId!,
          userId: user.id,
          branchId,
          request,
          receipt: provisional,
          state: "pending",
          attempts: 0,
          error: "",
          createdAt: new Date().toISOString(),
          retryAt: 0,
        },
        products,
      );
      setCart([]);
      setCustomer("");
      setPayments([{ method: "CASH", amount: "" }]);
      await cache(`cart:${scope}`, []);
      if (navigator.onLine) {
        try {
          await synchronize(user, true);
        } catch (e) {
          notify({
            message: `Saved locally. ${(e as Error).message}`,
            error: true,
          });
        }
      }
      const entry = (await queueFor(user)).find((q) => q.id === id)!;
      receipt(entry.ack || entry.receipt);
      notify({
        message:
          entry.state === "acknowledged"
            ? "Sale recorded. Thank you!"
            : entry.state === "conflict"
              ? "Server review required. See Sync queue."
              : "Provisional sale saved on this device.",
        error: entry.state === "conflict",
      });
      refresh();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <div className="checkout-layout">
      <section className="catalog-panel">
        <div className="pos-search">
          <Search size={19} />
          <input
            ref={searchRef}
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search products, SKU or scan a barcode"
            aria-label="Search or scan products"
            onKeyDown={(e) => {
              if (e.key === "Enter") {
                e.preventDefault();
                const p =
                  products.find(
                    (p) => p.barcode === search || p.sku === search,
                  ) || filtered[0];
                if (p) add(p);
              }
            }}
          />
          <span className="keyboard-hint">
            <Barcode size={15} /> Enter
          </span>
          <button
            className="icon-button"
            aria-label="Scan with camera"
            onClick={() => setCamera(true)}
          >
            <Camera size={20} />
          </button>
        </div>
        <div className="catalog-meta">
          <span>{products.length} cached products</span>
          <span>Stock is provisional until server validation</span>
        </div>
        <div className="product-grid">
          {filtered.map((p) => (
            <motion.button
              key={p.id}
              className="product-card"
              onClick={() => add(p)}
              whileHover={{ y: -3 }}
              whileTap={{ scale: 0.98 }}
            >
              <span className="product-monogram">
                {p.name.slice(0, 2).toUpperCase()}
              </span>
              <span className="product-stock">
                {Number(p.quantity)} {p.unit}
              </span>
              <strong>{p.name}</strong>
              <small>{p.sku}</small>
              <span className="product-price">
                {money(Number(p.selling_price))}
                <span>
                  <Plus size={15} />
                </span>
              </span>
            </motion.button>
          ))}
        </div>
        {!filtered.length && (
          <Empty title="No products in this selection">
            Add products and opening stock, or change your search. USB and
            Bluetooth HID scanners type into the search field.
          </Empty>
        )}
      </section>
      <section className="cart-panel">
        <header>
          <div>
            <ShoppingBag size={19} />
            <h3>Current sale</h3>
          </div>
          <span>{cart.length} items</span>
        </header>
        <select
          aria-label="Customer for this sale"
          value={customer}
          onChange={(e) => setCustomer(e.target.value)}
        >
          <option value="">Walk-in customer</option>
          {customers.map((c) => (
            <option key={c.id} value={c.id}>
              {c.name} · Due {money(Number(c.balance))}
            </option>
          ))}
        </select>
        <div className="cart-lines">
          <AnimatePresence initial={false}>
            {cart.map((l) => (
              <motion.div
                layout="position"
                key={l.product.id}
                className="cart-line"
                initial={{ opacity: 0 }}
                animate={{ opacity: 1 }}
                exit={{ opacity: 0 }}
              >
                <div className="cart-line-title">
                  <strong>{l.product.name}</strong>
                  <button
                    className="icon-button"
                    aria-label={`Remove ${l.product.name}`}
                    onClick={() =>
                      setCart((lines) =>
                        lines.filter((x) => x.product.id !== l.product.id),
                      )
                    }
                  >
                    <Trash2 size={14} />
                  </button>
                </div>
                <small>
                  {money(Number(l.product.selling_price))} / {l.product.unit}
                </small>
                <div className="cart-line-controls">
                  <div className="quantity-control">
                    <button
                      aria-label={`Decrease ${l.product.name}`}
                      onClick={() => {
                        const next = new Decimal(l.quantity || 0).minus(1);
                        if (next.gt(0))
                          change(l.product.id, "quantity", next.toString());
                      }}
                    >
                      <Minus size={12} />
                    </button>
                    <input
                      aria-label={`Quantity for ${l.product.name}`}
                      type="number"
                      min="0.001"
                      step="0.001"
                      value={l.quantity}
                      onChange={(e) =>
                        change(l.product.id, "quantity", e.target.value)
                      }
                    />
                    <button
                      aria-label={`Increase ${l.product.name}`}
                      onClick={() =>
                        change(
                          l.product.id,
                          "quantity",
                          new Decimal(l.quantity || 0).plus(1).toString(),
                        )
                      }
                    >
                      <Plus size={12} />
                    </button>
                  </div>
                  <label>
                    Discount
                    <input
                      aria-label={`Discount for ${l.product.name}`}
                      type="number"
                      min="0"
                      step="0.01"
                      value={l.discount}
                      onChange={(e) =>
                        change(l.product.id, "discount", e.target.value)
                      }
                    />
                  </label>
                  <strong>
                    {(() => {
                      try {
                        return money(lineTotal(l).total.toNumber());
                      } catch {
                        return "Check amount";
                      }
                    })()}
                  </strong>
                </div>
              </motion.div>
            ))}
          </AnimatePresence>
          {!cart.length && (
            <div className="cart-empty">
              <ShoppingBag size={30} />
              <h3>A fresh start.</h3>
              <p>Select a product to begin the sale.</p>
            </div>
          )}
        </div>
        <div className="cart-summary">
          <p>
            Subtotal <span>{money(totals?.subtotal.toNumber() || 0)}</span>
          </p>
          <p>
            Discount <span>− {money(totals?.discount.toNumber() || 0)}</span>
          </p>
          <p>
            Tax <span>{money(totals?.tax.toNumber() || 0)}</span>
          </p>
          <div className="cart-grand-total">
            <span>Total</span>
            <motion.strong
              key={totals?.total.toFixed(2)}
              initial={{ opacity: 0.5 }}
              animate={{ opacity: 1 }}
            >
              {money(totals?.total.toNumber() || 0)}
            </motion.strong>
          </div>
          <div className="payment-heading">
            <strong>Payment</strong>
            <button
              className="text-button"
              onClick={() =>
                setPayments((p) => [...p, { method: "CARD", amount: "" }])
              }
              disabled={payments.length >= 8}
            >
              + Split payment
            </button>
          </div>
          {payments.map((p, i) => (
            <div className="payment-row" key={i}>
              <select
                aria-label={`Payment method ${i + 1}`}
                value={p.method}
                onChange={(e) =>
                  setPayments(
                    payments.map((v, j) =>
                      j === i ? { ...v, method: e.target.value } : v,
                    ),
                  )
                }
              >
                {["CASH", "CARD", "BANK", "OTHER"].map((m) => (
                  <option key={m}>{m}</option>
                ))}
              </select>
              <input
                aria-label={`Payment amount ${i + 1}`}
                type="number"
                min="0"
                step="0.01"
                value={p.amount}
                onChange={(e) =>
                  setPayments(
                    payments.map((v, j) =>
                      j === i ? { ...v, amount: e.target.value } : v,
                    ),
                  )
                }
              />
              {payments.length > 1 && (
                <button
                  className="icon-button"
                  aria-label="Remove split payment"
                  onClick={() =>
                    setPayments(payments.filter((_, j) => j !== i))
                  }
                >
                  <Trash2 size={14} />
                </button>
              )}
            </div>
          ))}
          <button
            className="text-button exact-amount"
            onClick={() => {
              if (totals)
                setPayments([
                  {
                    method: payments[0].method,
                    amount: totals.total.toFixed(2),
                  },
                ]);
            }}
          >
            Use exact total
          </button>
          {!totals && cart.length > 0 && (
            <Alert>Check quantities and discounts before checkout.</Alert>
          )}
          {error && <Alert>{error}</Alert>}
          <button
            className="button primary checkout-button"
            disabled={busy || !cart.length || !totals || !ready}
            onClick={() => void complete()}
          >
            {busy ? (
              <Spinner />
            ) : navigator.onLine ? (
              "Complete sale"
            ) : (
              "Save provisional sale"
            )}
          </button>
          <small className="checkout-note">
            {navigator.onLine
              ? "Server-priced · Stock validated · Traceable payments"
              : "Offline · Saved locally · Stock and pricing need server validation"}
          </small>
        </div>
      </section>
      <AnimatePresence>
        {camera && (
          <Suspense fallback={<Spinner />}>
            <Scanner
              scanned={(value) => void scan(value)}
              close={closeCamera}
            />
          </Suspense>
        )}
      </AnimatePresence>
    </div>
  );
}
