import { useCallback, useEffect, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import {
  Activity,
  ArrowRight,
  Building2,
  CreditCard,
  LayoutDashboard,
  LogOut,
  Menu,
  Moon,
  Package,
  Plus,
  RefreshCw,
  Search,
  Settings,
  ShoppingBag,
  Store,
  Sun,
  Truck,
  Users,
  Wallet,
  Wifi,
} from "lucide-react";
import { api, ApiError, date, money } from "../../api";
import type { Page, User } from "../../api";
import type { Notice } from "../../types";
import { Alert, Empty, Logo, Modal } from "../../components/ui";
import type { Branch, Party, Product, Receipt } from "./model";
import {
  cache,
  cached,
  queueFor,
  scopeFor,
  synchronize,
  registerDevice,
} from "./offline";
import type { QueuedSale } from "./offline";
import { Checkout } from "./Checkout";
import { ResourceForm } from "./Forms";
import type { Field } from "./Forms";
import { PurchaseDialog, ReturnDialog } from "./Transactions";
import { ReceiptDialog } from "./Receipt";
import { Reports } from "./Reports";
import { downloadCsv } from "./export";
import type { Summary } from "./Reports";
import { HardwarePanel } from "./hardware";
import "./retail.css";

type View =
  | "overview"
  | "pos"
  | "products"
  | "sales"
  | "customers"
  | "suppliers"
  | "purchases"
  | "expenses"
  | "cash"
  | "branches"
  | "employees"
  | "sync"
  | "settings";
type RecordRow = Record<string, unknown>;
type FormSpec = {
  title: string;
  fields: Field[];
  path: string;
  method?: string;
  initial?: RecordRow;
  transform?: (v: RecordRow) => RecordRow;
  idempotent?: boolean;
};
const nav: { id: View; label: string; icon: typeof Store; roles: string[] }[] =
  [
    {
      id: "overview",
      label: "Overview & reports",
      icon: LayoutDashboard,
      roles: ["OWNER", "MANAGER", "ACCOUNTANT"],
    },
    {
      id: "pos",
      label: "Point of sale",
      icon: ShoppingBag,
      roles: ["OWNER", "MANAGER", "CASHIER"],
    },
    {
      id: "products",
      label: "Products & inventory",
      icon: Package,
      roles: ["OWNER", "MANAGER", "INVENTORY", "CASHIER"],
    },
    {
      id: "sales",
      label: "Sales & returns",
      icon: CreditCard,
      roles: ["OWNER", "MANAGER", "ACCOUNTANT", "CASHIER"],
    },
    {
      id: "customers",
      label: "Customers & udhaar",
      icon: Users,
      roles: ["OWNER", "MANAGER", "ACCOUNTANT", "CASHIER"],
    },
    {
      id: "suppliers",
      label: "Suppliers",
      icon: Truck,
      roles: ["OWNER", "MANAGER", "ACCOUNTANT", "INVENTORY"],
    },
    {
      id: "purchases",
      label: "Purchases",
      icon: Store,
      roles: ["OWNER", "MANAGER", "INVENTORY", "ACCOUNTANT"],
    },
    {
      id: "expenses",
      label: "Expenses",
      icon: Wallet,
      roles: ["OWNER", "MANAGER", "ACCOUNTANT"],
    },
    {
      id: "cash",
      label: "Cash book",
      icon: Wallet,
      roles: ["OWNER", "MANAGER", "ACCOUNTANT"],
    },
    {
      id: "branches",
      label: "Branches",
      icon: Building2,
      roles: ["OWNER", "MANAGER", "INVENTORY", "ACCOUNTANT", "CASHIER"],
    },
    {
      id: "employees",
      label: "Team & permissions",
      icon: Users,
      roles: ["OWNER"],
    },
    {
      id: "sync",
      label: "Sync queue",
      icon: RefreshCw,
      roles: ["OWNER", "MANAGER", "CASHIER", "INVENTORY", "ACCOUNTANT"],
    },
    {
      id: "settings",
      label: "Workspace & hardware",
      icon: Settings,
      roles: ["OWNER", "MANAGER", "CASHIER", "INVENTORY", "ACCOUNTANT"],
    },
  ];
const today = () => new Date().toISOString().slice(0, 10);
const paymentFields: Field[] = [
  {
    name: "amount",
    label: "Amount",
    type: "number",
    min: "0.01",
    step: "0.01",
  },
  {
    name: "method",
    label: "Method",
    options: ["CASH", "CARD", "BANK", "OTHER"].map((id) => ({ id, name: id })),
  },
];
async function remoteOrCache<T>(key: string, path: string): Promise<T> {
  try {
    const result = await api<T>(path);
    await cache(key, result);
    return result;
  } catch (e) {
    if (e instanceof ApiError && (e.status === 0 || e.status >= 500)) {
      const local = await cached<T>(key);
      if (local !== undefined) return local;
    }
    throw e;
  }
}
export function ShopConsole({
  user,
  logout,
  notify,
}: {
  user: User;
  logout: () => Promise<void>;
  notify: (n: Notice) => void;
}) {
  const links = nav.filter((n) => n.roles.includes(user.role)),
    [view, setView] = useState<View>(links[0].id),
    [branch, setBranch] = useState(""),
    [branches, setBranches] = useState<Branch[]>([]),
    [business, setBusiness] = useState<RecordRow | null>(null),
    [products, setProducts] = useState<Product[]>([]),
    [customers, setCustomers] = useState<Party[]>([]),
    [suppliers, setSuppliers] = useState<Party[]>([]),
    [groups, setGroups] = useState<{ categories: Branch[]; brands: Branch[] }>({
      categories: [],
      brands: [],
    }),
    [rows, setRows] = useState<RecordRow[]>([]),
    [summary, setSummary] = useState<Summary | null>(null),
    [queue, setQueue] = useState<QueuedSale[]>([]),
    [loading, setLoading] = useState(true),
    [error, setError] = useState(""),
    [form, setForm] = useState<FormSpec | null>(null),
    [purchase, setPurchase] = useState(false),
    [receipt, setReceipt] = useState<Receipt | null>(null),
    [refund, setRefund] = useState<Receipt | null>(null),
    [statement, setStatement] = useState<{
      name: string;
      items: RecordRow[];
    } | null>(null),
    [refresh, setRefresh] = useState(0),
    [search, setSearch] = useState(""),
    [page, setPage] = useState(1),
    [catalogPage, setCatalogPage] = useState(1),
    [catalogTotal, setCatalogTotal] = useState(0),
    [mobile, setMobile] = useState(false),
    [online, setOnline] = useState(navigator.onLine),
    [syncBusy, setSyncBusy] = useState(false),
    [dark, setDark] = useState(() => localStorage.getItem("theme") === "dark"),
    [from, setFrom] = useState(today),
    [to, setTo] = useState(today);
  const canStock = ["OWNER", "MANAGER", "INVENTORY"].includes(user.role),
    canFinance = ["OWNER", "MANAGER", "ACCOUNTANT"].includes(user.role),
    canManage = ["OWNER", "MANAGER"].includes(user.role),
    scope = branch ? scopeFor(user, branch) : "";
  const closeForm = useCallback(() => setForm(null), []),
    closeReceipt = useCallback(() => setReceipt(null), []),
    closePurchase = useCallback(() => setPurchase(false), []),
    closeRefund = useCallback(() => setRefund(null), []),
    closeStatement = useCallback(() => setStatement(null), []),
    reload = useCallback(() => setRefresh((n) => n + 1), []);
  useEffect(() => {
    document.documentElement.dataset.theme = dark ? "dark" : "light";
    localStorage.setItem("theme", dark ? "dark" : "light");
    return () => {
      delete document.documentElement.dataset.theme;
    };
  }, [dark]);
  useEffect(() => {
    const changed = () => setOnline(navigator.onLine);
    window.addEventListener("online", changed);
    window.addEventListener("offline", changed);
    return () => {
      window.removeEventListener("online", changed);
      window.removeEventListener("offline", changed);
    };
  }, []);
  useEffect(() => {
    let alive = true;
    const update = () =>
      void queueFor(user)
        .then((q) => {
          if (alive) setQueue(q);
        })
        .catch((e) => {
          if (alive)
            setError(`Offline storage unavailable: ${(e as Error).message}`);
        });
    update();
    window.addEventListener("dukaan-queue", update);
    const interval = setInterval(() => {
      if (navigator.onLine)
        void synchronize(user).catch(() => {
          /* queue entries remain unchanged until sign-in is restored */
        });
    }, 30000);
    return () => {
      alive = false;
      clearInterval(interval);
      window.removeEventListener("dukaan-queue", update);
    };
  }, [user]);
  useEffect(() => {
    let alive = true;
    async function load() {
      try {
        const prefix = `workspace:${user.businessId}:${user.id}`;
        const [b, list] = await Promise.all([
          remoteOrCache<RecordRow>(`${prefix}:business`, "/businesses/current"),
          remoteOrCache<Branch[]>(`${prefix}:branches`, "/branches"),
        ]);
        if (alive) {
          setBusiness(b);
          setBranches(list);
          setBranch((current) =>
            list.some((x) => x.id === current) ? current : list[0]?.id || "",
          );
        }
      } catch (e) {
        if (alive) {
          setError((e as Error).message);
          setLoading(false);
        }
      }
    }
    void load();
    return () => {
      alive = false;
    };
  }, [user, refresh]);
  useEffect(() => {
    let alive = true;
    async function load() {
      if (!branch) {
        setLoading(false);
        return;
      }
      setLoading(true);
      setError("");
      try {
        if (["pos", "products", "purchases"].includes(view)) {
          const catalog = await remoteOrCache<Page<Product>>(
            `catalog-page:${scope}:${catalogPage}`,
            `/products?branchId=${branch}&page=${catalogPage}`,
          );
          if (alive) {
            setProducts((old) =>
              catalogPage === 1
                ? catalog.items
                : [
                    ...old.filter(
                      (p) => !catalog.items.some((n) => n.id === p.id),
                    ),
                    ...catalog.items,
                  ],
            );
            setCatalogTotal(catalog.total);
          }
          if (canStock) {
            const [categories, brands] = await Promise.all([
              remoteOrCache<Branch[]>(`categories:${scope}`, "/categories"),
              remoteOrCache<Branch[]>(`brands:${scope}`, "/brands"),
            ]);
            if (alive) setGroups({ categories, brands });
          }
        }
        if (["pos", "customers"].includes(view)) {
          const c = await remoteOrCache<Party[]>(
            `customers:${scope}`,
            "/customers",
          );
          if (alive) setCustomers(c);
        }
        if (["suppliers", "purchases"].includes(view)) {
          const s = await remoteOrCache<Party[]>(
            `suppliers:${scope}`,
            "/suppliers",
          );
          if (alive) setSuppliers(s);
        }
        if (view === "overview") {
          const data = await remoteOrCache<Summary>(
            `report:${scope}:${from}:${to}`,
            `/reports/summary?branchId=${branch}&from=${from}&to=${to}`,
          );
          if (alive) setSummary(data);
        }
        const endpoint: string | undefined = (
          {
            sales: `/sales?branchId=${branch}&page=${page}`,
            purchases: `/purchases?branchId=${branch}&page=${page}`,
            expenses: `/expenses?branchId=${branch}&page=${page}`,
            cash: `/cash-movements?branchId=${branch}&page=${page}`,
            employees: "/employees",
            settings: "/devices",
          } as Partial<Record<View, string>>
        )[view];
        if (endpoint) {
          const data = await remoteOrCache<RecordRow[]>(
            `list:${scope}:${view}:${page}`,
            endpoint,
          );
          if (alive) setRows(data);
        }
      } catch (e) {
        if (alive) setError((e as Error).message);
      } finally {
        if (alive) setLoading(false);
      }
    }
    void load();
    return () => {
      alive = false;
    };
  }, [branch, view, scope, refresh, catalogPage, canStock, page, from, to]);
  async function sync() {
    setSyncBusy(true);
    try {
      await synchronize(user, true);
      reload();
      notify({
        message:
          "Synchronization attempted. Review each transaction’s status below.",
      });
    } catch (e) {
      notify({ message: (e as Error).message, error: true });
    } finally {
      setSyncBusy(false);
    }
  }
  function navigate(v: View) {
    setView(v);
    setSearch("");
    setRows([]);
    setPage(1);
    setCatalogPage(1);
    setMobile(false);
    setError("");
  }
  function saved() {
    reload();
    notify({ message: "Record saved to the server." });
  }
  function productForm(p?: Product) {
    setForm({
      title: p ? "Edit product" : "Add a product",
      path: p ? `/products/${p.id}` : "/products",
      method: p ? "PUT" : "POST",
      initial: { version: p?.version ?? 1, archived: false },
      fields: [
        { name: "name", label: "Product name", value: p?.name },
        { name: "sku", label: "SKU", value: p?.sku },
        {
          name: "barcode",
          label: "Barcode",
          required: false,
          value: p?.barcode || "",
        },
        { name: "unit", label: "Unit", value: p?.unit || "piece" },
        {
          name: "sellingPrice",
          label: "Selling price · PKR",
          type: "number",
          min: "0",
          step: "0.01",
          value: p?.selling_price ?? 0,
        },
        {
          name: "purchasePrice",
          label: "Default purchase cost · PKR",
          type: "number",
          min: "0",
          step: "0.0001",
          value: p?.purchase_price ?? 0,
        },
        {
          name: "taxRate",
          label: "Tax rate · %",
          type: "number",
          min: "0",
          max: "100",
          step: "0.001",
          value: p?.tax_rate ?? 0,
        },
        {
          name: "minimumStock",
          label: "Low-stock threshold",
          type: "number",
          min: "0",
          step: "0.001",
          value: p?.minimum_stock ?? 0,
        },
        {
          name: "categoryId",
          label: "Category",
          required: false,
          options: [
            { id: "none", name: "Uncategorized" },
            ...groups.categories,
          ],
          value: p?.category_id || "none",
        },
        {
          name: "brandId",
          label: "Brand",
          required: false,
          options: [{ id: "none", name: "No brand" }, ...groups.brands],
          value: p?.brand_id || "none",
        },
        {
          name: "parentId",
          label: "Variant of",
          required: false,
          options: [
            { id: "none", name: "Standalone product" },
            ...products.filter((x) => x.id !== p?.id),
          ],
          value: p?.parent_id || "none",
        },
        {
          name: "attributes",
          label: "Configurable attributes · JSON",
          type: "json",
          value: JSON.stringify(p?.attributes || {}),
          hint: 'e.g. {"size":"M","colour":"Blue","batch":"A1","expiry":"2027-01-01"}',
        },
      ],
      transform: (v) => ({
        ...v,
        categoryId: v.categoryId === "none" ? null : v.categoryId,
        brandId: v.brandId === "none" ? null : v.brandId,
        parentId: v.parentId === "none" ? null : v.parentId,
        barcode: v.barcode || null,
      }),
    });
  }
  function partyForm(kind: "customers" | "suppliers", p?: Party) {
    setForm({
      title: p
        ? "Edit details"
        : kind === "customers"
          ? "Add a customer"
          : "Add a supplier",
      path: `/${kind}${p ? `/${p.id}` : ""}`,
      method: p ? "PUT" : "POST",
      initial: { creditLimit: 0 },
      fields: [
        { name: "name", label: "Name", value: p?.name },
        {
          name: "phone",
          label: "Phone",
          required: false,
          value: p?.phone || "",
        },
        ...(kind === "customers" && user.role !== "CASHIER"
          ? [
              {
                name: "creditLimit",
                label: "Credit limit · PKR",
                type: "number",
                min: "0",
                step: "0.01",
                value: p?.credit_limit || 0,
              },
            ]
          : []),
      ],
    });
  }
  async function ledger(kind: "customers" | "suppliers", p: Party) {
    try {
      const items = await api<RecordRow[]>(
        `/${kind}/${p.id}/ledger?branchId=${branch}`,
      );
      setStatement({ name: p.name, items });
    } catch (e) {
      notify({ message: (e as Error).message, error: true });
    }
  }
  async function invoice(id: string, returning = false) {
    try {
      const data = await api<Receipt>(`/sales/${id}`);
      if (returning) setRefund(data);
      else setReceipt(data);
    } catch (e) {
      notify({ message: (e as Error).message, error: true });
    }
  }
  function add() {
    if (view === "products") productForm();
    else if (view === "customers" || view === "suppliers") partyForm(view);
    else if (view === "purchases") setPurchase(true);
    else if (view === "branches")
      setForm({
        title: "Create branch",
        path: "/branches",
        fields: [{ name: "name", label: "Branch name" }],
      });
    else if (view === "employees")
      setForm({
        title: "Invite an employee",
        path: "/employees",
        initial: { branchId: branch },
        fields: [
          { name: "name", label: "Full name" },
          { name: "email", label: "Email", type: "email" },
          {
            name: "role",
            label: "Role",
            options: ["MANAGER", "CASHIER", "INVENTORY", "ACCOUNTANT"].map(
              (id) => ({ id, name: id }),
            ),
          },
          {
            name: "branchId",
            label: "Assigned branch",
            options: branches,
            value: branch,
          },
        ],
      });
    else if (view === "expenses")
      setForm({
        title: "Record expense",
        path: "/expenses",
        idempotent: true,
        initial: { branchId: branch },
        fields: [
          {
            name: "category",
            label: "Category",
            options: [
              "Rent",
              "Electricity",
              "Salaries",
              "Transport",
              "Maintenance",
              "Other",
            ].map((id) => ({ id, name: id })),
          },
          { name: "note", label: "Description" },
          ...paymentFields,
          {
            name: "expenseDate",
            label: "Expense date",
            type: "date",
            value: today(),
            max: today(),
          },
        ],
      });
    else if (view === "cash")
      setForm({
        title: "Owner cash movement",
        path: "/cash-movements",
        idempotent: true,
        initial: { branchId: branch },
        fields: [
          {
            name: "amount",
            label: "Amount · positive deposit, negative withdrawal",
            type: "number",
            step: "0.01",
          },
          { name: "reason", label: "Reason" },
        ],
      });
  }
  const visibleProducts = products.filter((p) =>
      `${p.name} ${p.sku} ${p.barcode || ""}`
        .toLowerCase()
        .includes(search.toLowerCase()),
    ),
    pending = queue.filter((q) => q.state !== "acknowledged"),
    label = nav.find((n) => n.id === view)!.label,
    addAllowed =
      (view === "products" && canStock) ||
      (["customers", "suppliers"].includes(view) &&
        (canManage ||
          (view === "customers" && user.role === "CASHIER") ||
          (view === "suppliers" && user.role === "INVENTORY"))) ||
      (view === "purchases" && canStock) ||
      (["expenses", "cash"].includes(view) && canFinance) ||
      (["branches", "employees"].includes(view) && user.role === "OWNER");
  const rowList =
    view === "customers" ? customers : view === "suppliers" ? suppliers : rows;
  return (
    <div className="console-shell retail-shell">
      {mobile && (
        <div className="sidebar-scrim" onClick={() => setMobile(false)} />
      )}
      <aside className={`sidebar ${mobile ? "open" : ""}`}>
        <Logo />
        <div className="merchant-workspace">
          <span className="workspace-icon">
            <Store size={21} />
          </span>
          <div>
            <strong>{String(business?.name || "Your business")}</strong>
            <small>{user.role.toLowerCase()}</small>
          </div>
        </div>
        <nav>
          {links.map((n) => (
            <button
              key={n.id}
              className={`nav-item ${view === n.id ? "selected" : ""}`}
              onClick={() => navigate(n.id)}
            >
              <n.icon size={18} />
              <span>{n.label}</span>
              {n.id === "sync" && pending.length > 0 && (
                <small>{pending.length}</small>
              )}
            </button>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <button className="nav-item" onClick={() => setDark(!dark)}>
            {dark ? <Sun size={17} /> : <Moon size={17} />}
            <span>{dark ? "Light appearance" : "Dark appearance"}</span>
          </button>
          <button
            className="nav-item"
            onClick={() =>
              void logout().catch((e) =>
                notify({ message: (e as Error).message, error: true }),
              )
            }
          >
            <LogOut size={17} />
            <span>Sign out</span>
          </button>
          <div className="sidebar-user">
            <span className="user-avatar">{user.name[0]}</span>
            <div>
              <strong>{user.name}</strong>
              <small>{user.email}</small>
            </div>
          </div>
        </div>
      </aside>
      <div className="console-main">
        <header className="topbar">
          <div className="breadcrumb">
            <button
              className="icon-button mobile-menu"
              aria-label="Open navigation"
              onClick={() => setMobile(true)}
            >
              <Menu size={20} />
            </button>
            <span>Workspace</span>
            <ArrowRight size={12} />
            <strong>{label}</strong>
          </div>
          <div className="topbar-right">
            <span className={`connect-state ${online ? "" : "offline"}`}>
              <Wifi size={13} />
              {online ? "Online" : "Offline · provisional"}
            </span>
            <select
              className="branch-select"
              aria-label="Current branch"
              value={branch}
              onChange={(e) => {
                setBranch(e.target.value);
                setCatalogPage(1);
                setProducts([]);
                setRows([]);
                setPage(1);
              }}
            >
              {branches.map((b) => (
                <option key={b.id} value={b.id}>
                  {b.name}
                </option>
              ))}
            </select>
          </div>
        </header>
        <main>
          <div className="page-heading">
            <div>
              <span className="eyebrow muted">
                SMART BUSINESS. SIMPLE MANAGEMENT.
              </span>
              <h1>
                {view === "overview"
                  ? `Good to see you, ${user.name.split(" ")[0]}.`
                  : label}
              </h1>
              <p>
                {view === "pos"
                  ? "Keep the queue moving. Every detail, accounted for."
                  : view === "sync"
                    ? "Your transactions stay here until the server acknowledges them."
                    : "Your business, thoughtfully organized."}
              </p>
            </div>
            {addAllowed && (
              <button
                className="button primary"
                disabled={!online}
                onClick={add}
              >
                <Plus size={16} />
                {view === "purchases"
                  ? "Receive purchase"
                  : view === "cash"
                    ? "Cash movement"
                    : `Add ${view === "products" ? "product" : view === "employees" ? "employee" : view === "branches" ? "branch" : view === "customers" ? "customer" : view === "suppliers" ? "supplier" : "expense"}`}
              </button>
            )}
          </div>
          {!online && (
            <div className="offline-banner">
              <Wifi size={16} /> Offline data is a cached snapshot. Inventory
              and invoices remain provisional until validated by the server.
            </div>
          )}
          {error && (
            <div className="error-row">
              <Alert>{error}</Alert>
              <button className="button secondary" onClick={reload}>
                Retry
              </button>
            </div>
          )}
          {view === "overview" && (
            <div className="report-filters">
              <button
                className="button secondary"
                onClick={() => {
                  setFrom(today());
                  setTo(today());
                }}
              >
                Today
              </button>
              <button
                className="button secondary"
                onClick={() => {
                  const y = new Date();
                  y.setUTCDate(y.getUTCDate() - 1);
                  setFrom(y.toISOString().slice(0, 10));
                  setTo(y.toISOString().slice(0, 10));
                }}
              >
                Yesterday
              </button>
              {[7, 30].map((n) => (
                <button
                  key={n}
                  className="button secondary"
                  onClick={() => {
                    const d = new Date();
                    d.setUTCDate(d.getUTCDate() - (n - 1));
                    setFrom(d.toISOString().slice(0, 10));
                    setTo(today());
                  }}
                >
                  Last {n} days
                </button>
              ))}
              <label>
                From
                <input
                  aria-label="Report start"
                  type="date"
                  value={from}
                  max={to}
                  onChange={(e) => setFrom(e.target.value)}
                />
              </label>
              <label>
                To
                <input
                  aria-label="Report end"
                  type="date"
                  value={to}
                  min={from}
                  onChange={(e) => setTo(e.target.value)}
                />
              </label>
            </div>
          )}
          {loading ? (
            <div className="retail-loading">
              <div className="skeleton" />
              <div className="skeleton" />
              <div className="skeleton" />
            </div>
          ) : (
            <AnimatePresence mode="wait">
              <motion.div
                key={`${view}:${branch}`}
                initial={{ opacity: 0 }}
                animate={{ opacity: 1 }}
                exit={{ opacity: 0 }}
                transition={{ duration: 0.15 }}
              >
                {view === "overview" && summary && (
                  <Reports summary={summary} from={from} to={to} />
                )}
                {view === "pos" && branch && (
                  <Checkout
                    key={branch}
                    user={user}
                    branchId={branch}
                    businessName={String(business?.name || "Smart Dukaan")}
                    products={products}
                    customers={customers}
                    notify={notify}
                    receipt={setReceipt}
                    refresh={reload}
                  />
                )}
                {view === "products" && (
                  <>
                    <div className="resource-toolbar">
                      <div className="search-input">
                        <Search size={16} />
                        <input
                          aria-label="Search cached catalog"
                          placeholder="Search cached products, SKU or barcode…"
                          value={search}
                          onChange={(e) => setSearch(e.target.value)}
                        />
                      </div>
                      {canStock && (
                        <>
                          <button
                            className="button secondary"
                            onClick={() =>
                              setForm({
                                title: "Create category",
                                path: "/categories",
                                fields: [
                                  { name: "name", label: "Category name" },
                                ],
                              })
                            }
                          >
                            + Category
                          </button>
                          <button
                            className="button secondary"
                            onClick={() =>
                              setForm({
                                title: "Create brand",
                                path: "/brands",
                                fields: [{ name: "name", label: "Brand name" }],
                              })
                            }
                          >
                            + Brand
                          </button>
                          <button
                            className="button secondary"
                            onClick={() =>
                              setForm({
                                title: "Transfer stock",
                                path: "/stock-transfers",
                                idempotent: true,
                                initial: { sourceBranchId: branch },
                                fields: [
                                  {
                                    name: "targetBranchId",
                                    label: "Destination branch",
                                    options: branches.filter(
                                      (b) => b.id !== branch,
                                    ),
                                  },
                                  {
                                    name: "productId",
                                    label: "Product",
                                    options: products,
                                  },
                                  {
                                    name: "quantity",
                                    label: "Quantity",
                                    type: "number",
                                    min: "0.001",
                                    step: "0.001",
                                  },
                                ],
                              })
                            }
                            disabled={
                              user.role !== "OWNER" || branches.length < 2
                            }
                          >
                            Transfer
                          </button>
                          <button
                            className="button secondary"
                            onClick={async () => {
                              try {
                                setStatement({
                                  name: "Stock movement history",
                                  items: await api<RecordRow[]>(
                                    `/stock-movements?branchId=${branch}`,
                                  ),
                                });
                              } catch (e) {
                                notify({
                                  message: (e as Error).message,
                                  error: true,
                                });
                              }
                            }}
                          >
                            History
                          </button>
                        </>
                      )}
                    </div>
                    <section className="panel">
                      {visibleProducts.length ? (
                        <div className="table-scroll">
                          <table>
                            <thead>
                              <tr>
                                <th>Product / SKU</th>
                                <th>Barcode</th>
                                <th>Price</th>
                                <th>Available</th>
                                <th>Tax</th>
                                {canStock && <th>Manage</th>}
                              </tr>
                            </thead>
                            <tbody>
                              {visibleProducts.map((p) => (
                                <tr key={p.id}>
                                  <td>
                                    <div className="business-cell">
                                      <span className="business-avatar">
                                        {p.name.slice(0, 2).toUpperCase()}
                                      </span>
                                      <div>
                                        <strong>{p.name}</strong>
                                        <small>
                                          {p.sku}
                                          {p.parent_id ? " · Variant" : ""}
                                        </small>
                                      </div>
                                    </div>
                                  </td>
                                  <td>{p.barcode || "—"}</td>
                                  <td>{money(Number(p.selling_price))}</td>
                                  <td>
                                    <span
                                      className={`stock-badge ${Number(p.quantity) <= Number(p.minimum_stock) ? "low" : ""}`}
                                    >
                                      {Number(p.quantity)} {p.unit}
                                    </span>
                                  </td>
                                  <td>{Number(p.tax_rate)}%</td>
                                  {canStock && (
                                    <td>
                                      <div className="row-actions">
                                        <button
                                          className="text-button"
                                          onClick={() => productForm(p)}
                                        >
                                          Edit
                                        </button>
                                        <button
                                          className="text-button"
                                          onClick={() =>
                                            setForm({
                                              title: `Adjust ${p.name}`,
                                              path: "/inventory/adjustments",
                                              idempotent: true,
                                              initial: {
                                                branchId: branch,
                                                productId: p.id,
                                              },
                                              fields: [
                                                {
                                                  name: "quantity",
                                                  label:
                                                    "Change in quantity · negative to remove stock",
                                                  type: "number",
                                                  step: "0.001",
                                                },
                                                {
                                                  name: "unitCost",
                                                  label:
                                                    "Unit cost for stock additions",
                                                  type: "number",
                                                  min: "0",
                                                  step: "0.0001",
                                                  value: p.purchase_price || 0,
                                                },
                                                {
                                                  name: "reason",
                                                  label:
                                                    "Reason / opening balance reference",
                                                },
                                              ],
                                            })
                                          }
                                        >
                                          Stock
                                        </button>
                                        <button
                                          className="text-button"
                                          onClick={() => {
                                            if (
                                              window.confirm(
                                                `Archive ${p.name}? Its transaction history will remain.`,
                                              )
                                            ) {
                                              setForm({
                                                title: `Archive ${p.name}`,
                                                path: `/products/${p.id}`,
                                                method: "PUT",
                                                initial: {
                                                  name: p.name,
                                                  sku: p.sku,
                                                  barcode: p.barcode,
                                                  unit: p.unit,
                                                  sellingPrice: p.selling_price,
                                                  purchasePrice:
                                                    p.purchase_price,
                                                  taxRate: p.tax_rate,
                                                  minimumStock: p.minimum_stock,
                                                  categoryId: p.category_id,
                                                  brandId: p.brand_id,
                                                  parentId: p.parent_id,
                                                  attributes: p.attributes,
                                                  version: p.version,
                                                  archived: true,
                                                },
                                                fields: [],
                                              });
                                            }
                                          }}
                                        >
                                          Archive
                                        </button>
                                      </div>
                                    </td>
                                  )}
                                </tr>
                              ))}
                            </tbody>
                          </table>
                        </div>
                      ) : (
                        <Empty title="A well-stocked beginning">
                          Create your first product, then add opening stock or
                          receive a supplier purchase.
                        </Empty>
                      )}
                    </section>
                  </>
                )}
                {[
                  "customers",
                  "suppliers",
                  "sales",
                  "purchases",
                  "expenses",
                  "cash",
                  "employees",
                ].includes(view) && (
                  <section className="panel">
                    <div className="panel-heading">
                      <div>
                        <h3>{label}</h3>
                        <p>
                          Persisted records ·{" "}
                          {["customers", "suppliers"].includes(view)
                            ? "up to 500 results"
                            : "100 records per page"}
                        </p>
                      </div>
                      <button
                        className="text-button"
                        onClick={() =>
                          downloadCsv(`${view}.csv`, rowList as RecordRow[])
                        }
                      >
                        Export CSV
                      </button>
                    </div>
                    {rowList.length ? (
                      <div className="table-scroll">
                        <table>
                          <thead>
                            <tr>
                              {view === "customers" || view === "suppliers" ? (
                                <>
                                  <th>Name</th>
                                  <th>Phone</th>
                                  <th>Outstanding</th>
                                  <th>Actions</th>
                                </>
                              ) : view === "employees" ? (
                                <>
                                  <th>Name</th>
                                  <th>Role</th>
                                  <th>Branch</th>
                                  <th>Access</th>
                                </>
                              ) : (
                                <>
                                  <th>Reference</th>
                                  <th>Date</th>
                                  <th>Amount</th>
                                  <th>Details</th>
                                </>
                              )}
                            </tr>
                          </thead>
                          <tbody>
                            {rowList.map((r) => {
                              const row = r as RecordRow;
                              const p = r as Party;
                              return (
                                <tr key={String(row.id)}>
                                  {view === "customers" ||
                                  view === "suppliers" ? (
                                    <>
                                      <td>{p.name}</td>
                                      <td>{p.phone || "—"}</td>
                                      <td>{money(Number(p.balance))}</td>
                                      <td>
                                        <div className="row-actions">
                                          {canManage && (
                                            <button
                                              className="text-button"
                                              onClick={() => partyForm(view, p)}
                                            >
                                              Edit
                                            </button>
                                          )}
                                          {canFinance && (
                                            <>
                                              <button
                                                className="text-button"
                                                onClick={() =>
                                                  void ledger(view, p)
                                                }
                                              >
                                                Statement
                                              </button>
                                              <button
                                                className="text-button"
                                                disabled={
                                                  Number(p.balance) <= 0
                                                }
                                                onClick={() =>
                                                  setForm({
                                                    title:
                                                      view === "customers"
                                                        ? "Receive customer payment"
                                                        : "Pay supplier",
                                                    path: `/${view}/${p.id}/payments`,
                                                    idempotent: true,
                                                    initial: {
                                                      branchId: branch,
                                                    },
                                                    fields: paymentFields,
                                                  })
                                                }
                                              >
                                                Payment
                                              </button>
                                            </>
                                          )}
                                        </div>
                                      </td>
                                    </>
                                  ) : view === "employees" ? (
                                    <>
                                      <td>
                                        <strong>{String(row.name)}</strong>
                                        <small className="table-secondary">
                                          {String(row.email)}
                                        </small>
                                      </td>
                                      <td>{String(row.role)}</td>
                                      <td>
                                        {String(
                                          row.branch_name || "All branches",
                                        )}
                                      </td>
                                      <td>
                                        {row.role === "OWNER" ? (
                                          "Owner"
                                        ) : (
                                          <button
                                            className="text-button"
                                            onClick={() =>
                                              setForm({
                                                title: row.active
                                                  ? "Disable employee access?"
                                                  : "Enable employee access?",
                                                path: `/employees/${row.id}`,
                                                method: "PATCH",
                                                initial: {
                                                  active: !row.active,
                                                },
                                                fields: [],
                                              })
                                            }
                                          >
                                            {row.active
                                              ? "Active · disable"
                                              : "Disabled · enable"}
                                          </button>
                                        )}
                                      </td>
                                    </>
                                  ) : (
                                    <>
                                      <td>
                                        {String(
                                          row.invoice_number ||
                                            row.category ||
                                            row.kind ||
                                            row.id,
                                        ).slice(0, 45)}
                                        <small className="table-secondary">
                                          {String(
                                            row.supplier_name || row.note || "",
                                          )}
                                        </small>
                                      </td>
                                      <td>
                                        {date(
                                          String(
                                            row.occurred_at ||
                                              row.expense_date ||
                                              row.created_at,
                                          ),
                                        )}
                                      </td>
                                      <td>
                                        {money(Number(row.total ?? row.amount))}
                                      </td>
                                      <td>
                                        {view === "sales" ? (
                                          <div className="row-actions">
                                            <button
                                              className="text-button"
                                              onClick={() =>
                                                void invoice(String(row.id))
                                              }
                                            >
                                              Receipt
                                            </button>
                                            {canManage && (
                                              <button
                                                className="text-button"
                                                onClick={() =>
                                                  void invoice(
                                                    String(row.id),
                                                    true,
                                                  )
                                                }
                                              >
                                                Return
                                              </button>
                                            )}
                                          </div>
                                        ) : (
                                          String(
                                            row.method ||
                                              `Paid ${money(Number(row.paid || 0))}`,
                                          )
                                        )}
                                      </td>
                                    </>
                                  )}
                                </tr>
                              );
                            })}
                          </tbody>
                        </table>
                      </div>
                    ) : (
                      <Empty title="A clean slate">
                        Records will appear here when you add real business
                        activity.
                      </Empty>
                    )}
                    {!["customers", "suppliers", "employees"].includes(
                      view,
                    ) && (
                      <div className="pagination">
                        <button
                          className="text-button"
                          disabled={page === 1}
                          onClick={() => setPage((n) => n - 1)}
                        >
                          Previous
                        </button>
                        <span>Page {page}</span>
                        <button
                          className="text-button"
                          disabled={rows.length < 100}
                          onClick={() => setPage((n) => n + 1)}
                        >
                          Next page
                        </button>
                      </div>
                    )}
                  </section>
                )}
                {view === "branches" && (
                  <div className="branch-cards">
                    {branches.map((b) => (
                      <section className="panel branch-card" key={b.id}>
                        <Building2 size={25} />
                        <h3>{b.name}</h3>
                        <small>{b.id}</small>
                        <button
                          className="text-button"
                          onClick={() => {
                            setBranch(b.id);
                            navigate(links[0].id);
                          }}
                        >
                          Open branch <ArrowRight size={14} />
                        </button>
                      </section>
                    ))}
                  </div>
                )}
                {view === "sync" && (
                  <section className="panel">
                    <div className="panel-heading">
                      <div>
                        <h3>Every sale, accounted for</h3>
                        <p>
                          {pending.length} pending · Acknowledged records are
                          retained, not deleted.
                        </p>
                      </div>
                      <button
                        className="button primary"
                        disabled={!online || syncBusy}
                        onClick={() => void sync()}
                      >
                        <RefreshCw
                          size={14}
                          className={syncBusy ? "spin" : ""}
                        />{" "}
                        Synchronize
                      </button>
                    </div>
                    {queue.length ? (
                      <div className="sync-list">
                        {queue.map((q) => (
                          <div className="sync-entry" key={q.id}>
                            <span className={`sync-indicator ${q.state}`} />
                            <div>
                              <strong>
                                {q.ack?.invoice_number ||
                                  q.receipt.invoice_number}
                              </strong>
                              <small>
                                {date(q.createdAt)} ·{" "}
                                {money(Number(q.receipt.total))} · {q.attempts}{" "}
                                attempts
                              </small>
                              {q.error && <p>{q.error}</p>}
                            </div>
                            <span className="label-tag">{q.state}</span>
                            <button
                              className="text-button"
                              onClick={() => setReceipt(q.ack || q.receipt)}
                            >
                              Receipt
                            </button>
                          </div>
                        ))}
                      </div>
                    ) : (
                      <Empty title="All clear">
                        Local sales and server acknowledgements will appear
                        here. Conflicts are never silently overwritten.
                      </Empty>
                    )}
                  </section>
                )}
                {view === "settings" && (
                  <>
                    <section className="panel owner-panel">
                      <span className="empty-icon">
                        <Store size={27} />
                      </span>
                      <div>
                        <h2>{String(business?.name || "Your business")}</h2>
                        <p>
                          {String(business?.plan_name || "")} · Expires{" "}
                          {business?.expires_at
                            ? date(String(business.expires_at))
                            : "—"}
                        </p>
                      </div>
                      <span className="label-tag">PKR · UTC</span>
                    </section>
                    <section className="panel settings-devices">
                      <div className="panel-heading">
                        <div>
                          <h3>Your registered devices</h3>
                          <p>
                            Revocation blocks future sales from that device.
                          </p>
                        </div>
                        <button
                          className="button secondary"
                          disabled={!online}
                          onClick={() =>
                            void registerDevice(user)
                              .then(() => {
                                reload();
                                notify({
                                  message:
                                    "Browser registered for offline billing.",
                                });
                              })
                              .catch((e) =>
                                notify({
                                  message: (e as Error).message,
                                  error: true,
                                }),
                              )
                          }
                        >
                          Register this browser
                        </button>
                      </div>
                      {rows.map((d) => (
                        <div className="device-row" key={String(d.id)}>
                          <div>
                            <strong>{String(d.name)}</strong>
                            <small>{String(d.id)}</small>
                          </div>
                          <button
                            className="text-button"
                            disabled={Boolean(d.revoked)}
                            onClick={() =>
                              setForm({
                                title: "Revoke device?",
                                path: `/devices/${d.id}`,
                                method: "DELETE",
                                fields: [],
                              })
                            }
                          >
                            {d.revoked ? "Revoked" : "Revoke"}
                          </button>
                        </div>
                      ))}
                      {!rows.length && (
                        <Empty title="No registered devices yet">
                          This browser is registered at its first online
                          checkout, before offline billing is allowed.
                        </Empty>
                      )}
                    </section>
                    <HardwarePanel />
                  </>
                )}
                {["pos", "products", "purchases"].includes(view) &&
                  catalogTotal > products.length && (
                    <div className="catalog-more">
                      <span>
                        {products.length} of {catalogTotal} products cached in
                        this view
                      </span>
                      <button
                        className="button secondary"
                        disabled={!online}
                        onClick={() => setCatalogPage((p) => p + 1)}
                      >
                        Load next 100 products
                      </button>
                    </div>
                  )}
                {!branch && !error && (
                  <Empty title="No assigned branch">
                    Ask your owner to assign a branch before accessing retail
                    operations.
                  </Empty>
                )}
              </motion.div>
            </AnimatePresence>
          )}
          <footer className="console-footer">
            <span>Smart business. Simple management.</span>
            <span>
              <Activity size={12} />{" "}
              {online ? "Connected workspace" : "Cached workspace"} ·{" "}
              {pending.length} pending
            </span>
          </footer>
        </main>
      </div>
      <AnimatePresence>
        {form && <ResourceForm {...form} close={closeForm} saved={saved} />}
        {purchase && (
          <PurchaseDialog
            branchId={branch}
            products={products}
            suppliers={suppliers}
            close={closePurchase}
            saved={saved}
          />
        )}
        {receipt && <ReceiptDialog receipt={receipt} close={closeReceipt} />}
        {refund && (
          <ReturnDialog invoice={refund} close={closeRefund} saved={saved} />
        )}
        {statement && (
          <Modal
            title={statement.name}
            subtitle="Traceable statement · every record retains its reference."
            close={closeStatement}
          >
            <div className="export-actions">
              <button
                className="button secondary"
                onClick={() => downloadCsv("statement.csv", statement.items)}
              >
                Export CSV
              </button>
              <button
                className="button secondary"
                onClick={() => window.print()}
              >
                Print / save PDF
              </button>
            </div>
            <div className="print-document table-scroll">
              <h3>{statement.name}</h3>
              <table>
                <thead>
                  <tr>
                    <th>Date</th>
                    <th>Kind</th>
                    <th>Amount / Qty</th>
                    <th>Balance</th>
                  </tr>
                </thead>
                <tbody>
                  {statement.items.map((i) => (
                    <tr key={String(i.id)}>
                      <td>{date(String(i.created_at))}</td>
                      <td>
                        {String(i.kind)}
                        <small className="table-secondary">
                          {String(i.reference_id)}
                        </small>
                      </td>
                      <td>{String(i.amount ?? i.quantity)}</td>
                      <td>
                        {i.running_balance !== undefined
                          ? money(Number(i.running_balance))
                          : String(i.name || "")}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Modal>
        )}
      </AnimatePresence>
    </div>
  );
}
