import { useCallback, useEffect, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import {
  Activity,
  ArrowRight,
  ArrowUpRight,
  Building2,
  Check,
  ChevronRight,
  CreditCard,
  LayoutDashboard,
  LockKeyhole,
  LogOut,
  Menu,
  Moon,
  Plus,
  Search,
  ShieldCheck,
  Sparkles,
  Store,
  Sun,
  Users,
  X,
} from "lucide-react";
import { api, date, money } from "../../api";
import type { Audit, Business, Overview, Page, Plan, User } from "../../api";
import type { Notice, View } from "../../types";
import { Logo, Spinner, Alert, Empty } from "../../components/ui";
import {
  BusinessDialog,
  BusinessEditDialog,
  SubscriptionDialog,
  StatusDialog,
} from "../../features/platform/BusinessDialogs";
import {
  Pager,
  Stat,
  BusinessTable,
} from "../../features/platform/BusinessTable";

const labels: Record<View, string> = {
  overview: "Overview",
  businesses: "Businesses",
  subscriptions: "Subscriptions",
  activity: "Activity log",
};
export function Console({
  user,
  logout,
  notify,
}: {
  user: User;
  logout: () => Promise<void>;
  notify: (n: Notice) => void;
}) {
  const [view, setView] = useState<View>("overview"),
    [mobile, setMobile] = useState(false),
    [dark, setDark] = useState(() => localStorage.getItem("theme") === "dark"),
    [overview, setOverview] = useState<Overview | null>(null),
    [plans, setPlans] = useState<Plan[]>([]),
    [businesses, setBusinesses] = useState<Page<Business> | null>(null),
    [activity, setActivity] = useState<Page<Audit> | null>(null),
    [page, setPage] = useState(1),
    [search, setSearch] = useState(""),
    [query, setQuery] = useState(""),
    [filter, setFilter] = useState("ALL"),
    [sort, setSort] = useState("created"),
    [refresh, setRefresh] = useState(0),
    [loading, setLoading] = useState(true),
    [error, setError] = useState(""),
    [add, setAdd] = useState(false),
    [subscription, setSubscription] = useState<Business | null>(null),
    [status, setStatus] = useState<Business | null>(null),
    [owner, setOwner] = useState<Record<string, unknown> | null>(null),
    [signingOut, setSigningOut] = useState(false);
  const [editing, setEditing] = useState<Business | null>(null);
  const closeEditing = useCallback(() => setEditing(null), []);
  const [now] = useState(() => new Date());
  const isAdmin = user.role === "SUPER_ADMIN";
  useEffect(() => {
    document.documentElement.dataset.theme = dark ? "dark" : "light";
    localStorage.setItem("theme", dark ? "dark" : "light");
    return () => {
      delete document.documentElement.dataset.theme;
    };
  }, [dark]);
  useEffect(() => {
    const timer = setTimeout(() => {
      setQuery(search);
      setPage(1);
    }, 250);
    return () => clearTimeout(timer);
  }, [search]);
  useEffect(() => {
    let active = true;
    async function load() {
      setLoading(true);
      setError("");
      try {
        if (!isAdmin) {
          const result = await api<Record<string, unknown>>(
            "/businesses/current",
          );
          if (active) setOwner(result);
        } else {
          const [o, p] = await Promise.all([
            api<Overview>("/admin/overview"),
            api<Plan[]>("/admin/plans"),
          ]);
          if (active) {
            setOverview(o);
            setPlans(p);
          }
          if (view === "activity") {
            const a = await api<Page<Audit>>(`/admin/audit-logs?page=${page}`);
            if (active) setActivity(a);
          } else if (view !== "overview") {
            const b = await api<Page<Business>>(
              `/admin/businesses?search=${encodeURIComponent(query)}&status=${filter}&sort=${sort}&page=${page}`,
            );
            if (active) setBusinesses(b);
          }
        }
      } catch (e) {
        if (active) setError((e as Error).message);
      } finally {
        if (active) setLoading(false);
      }
    }
    void load();
    return () => {
      active = false;
    };
  }, [view, page, query, filter, sort, refresh, isAdmin]);
  const closeAdd = useCallback(() => setAdd(false), []),
    closeSubscription = useCallback(() => setSubscription(null), []),
    closeStatus = useCallback(() => setStatus(null), []);
  function navigate(v: View) {
    setView(v);
    setPage(1);
    setSearch("");
    setQuery("");
    setFilter("ALL");
    setMobile(false);
  }
  function saved() {
    setRefresh((n) => n + 1);
  }
  async function signOut() {
    setSigningOut(true);
    try {
      await logout();
    } catch (e) {
      notify({ message: (e as Error).message, error: true });
    } finally {
      setSigningOut(false);
    }
  }
  const nav = [
    { view: "overview" as const, icon: <LayoutDashboard size={19} /> },
    { view: "businesses" as const, icon: <Building2 size={19} /> },
    { view: "subscriptions" as const, icon: <CreditCard size={19} /> },
    { view: "activity" as const, icon: <Activity size={19} /> },
  ];
  return (
    <div className="console-shell">
      {mobile && (
        <div className="sidebar-scrim" onClick={() => setMobile(false)} />
      )}
      <aside className={`sidebar ${mobile ? "open" : ""}`}>
        <Logo />
        <div className="workspace-switch">
          <span className="workspace-icon">
            <ShieldCheck size={20} />
          </span>
          <div>
            <strong>
              {isAdmin ? "Platform workspace" : "Business workspace"}
            </strong>
            <small>
              {isAdmin ? "Super administrator" : user.role.toLowerCase()}
            </small>
          </div>
          <LockKeyhole size={13} />
        </div>
        <span className="nav-label">WORKSPACE</span>
        <nav>
          {(isAdmin ? nav : nav.slice(0, 1)).map((n) => (
            <button
              key={n.view}
              className={view === n.view ? "nav-item selected" : "nav-item"}
              onClick={() => navigate(n.view)}
            >
              {n.icon}
              <span>{labels[n.view]}</span>
              {view === n.view && (
                <motion.span layoutId="nav-active" className="nav-active" />
              )}
              {n.view === "businesses" && overview && (
                <small>{overview.total}</small>
              )}
            </button>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <div className="sidebar-note">
            <span className="note-spark">
              <Sparkles size={18} />
            </span>
            <strong>Small shops. Big futures.</strong>
            <p>
              A simpler way to build
              <br />
              something that matters.
            </p>
            <div className="note-line" />
          </div>
          <button className="nav-item" onClick={() => setDark(!dark)}>
            {dark ? <Sun size={18} /> : <Moon size={18} />}
            <span>{dark ? "Light appearance" : "Dark appearance"}</span>
          </button>
          <button className="nav-item" disabled={signingOut} onClick={signOut}>
            {signingOut ? <Spinner /> : <LogOut size={18} />}
            <span>Sign out</span>
          </button>
          <div className="sidebar-user">
            <span className="user-avatar">{user.name.slice(0, 1)}</span>
            <div>
              <strong>{user.name}</strong>
              <small>{user.email}</small>
            </div>
            <span className="online-dot" />
          </div>
        </div>
      </aside>
      <div className="console-main">
        <header className="topbar">
          <div className="breadcrumb">
            <button
              className="icon-button mobile-menu"
              onClick={() => setMobile(!mobile)}
              aria-label="Toggle navigation"
            >
              <Menu size={20} />
            </button>
            <span>{isAdmin ? "Platform" : "Workspace"}</span>
            <ChevronRight size={13} />
            <strong>{labels[view]}</strong>
          </div>
          <div className="topbar-right">
            <span className="connection">
              <span className="tiny-dot" />{" "}
              {error ? "Connection issue" : "Connected workspace"}
            </span>
            <span className="topbar-divider" />
            <span className="user-avatar small">{user.name.slice(0, 1)}</span>
          </div>
        </header>
        <main>
          <AnimatePresence mode="wait">
            <motion.div
              key={view}
              initial={{ opacity: 0, y: 7 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -4 }}
              transition={{ duration: 0.2 }}
            >
              <div className="page-heading">
                <div>
                  <div className="eyebrow muted">
                    {isAdmin
                      ? "YOUR PLATFORM, AT A GLANCE"
                      : "YOUR BUSINESS, CONNECTED"}
                  </div>
                  <h1>
                    {isAdmin
                      ? view === "overview"
                        ? "A good day to grow."
                        : labels[view]
                      : `Welcome, ${user.name.split(" ")[0]}.`}
                    <span className="heading-dot">
                      {view === "overview" ? " ✦" : ""}
                    </span>
                  </h1>
                  <p>
                    {view === "overview"
                      ? "A little perspective on everything you’re building."
                      : view === "businesses"
                        ? "Every business. One thoughtfully organized place."
                        : view === "subscriptions"
                          ? "Keep every workspace on the right plan."
                          : "A clear record of the actions that matter."}
                  </p>
                </div>
                {isAdmin && view !== "activity" && (
                  <button
                    className="button primary"
                    onClick={() => setAdd(true)}
                    disabled={!plans.length}
                  >
                    <Plus size={17} /> Add business
                  </button>
                )}
              </div>
              {error && (
                <div className="error-row">
                  <Alert>{error}</Alert>
                  <button className="button secondary" onClick={saved}>
                    Try again
                  </button>
                </div>
              )}
              {isAdmin ? (
                <>
                  {view === "overview" ? (
                    <>
                      <div className="stats-grid">
                        <Stat
                          label="Total businesses"
                          value={overview?.total}
                          icon={<Building2 size={19} />}
                          note="Across your platform"
                          index={0}
                        />
                        <Stat
                          label="Active businesses"
                          value={overview?.active}
                          icon={<Store size={19} />}
                          note="Open for business"
                          index={1}
                        />
                        <Stat
                          label="Active subscriptions"
                          value={overview?.active_subscriptions}
                          icon={<CreditCard size={19} />}
                          note="Within subscription period"
                          index={2}
                        />
                        <Stat
                          label="Needs attention"
                          value={overview?.expired_subscriptions}
                          icon={<Activity size={19} />}
                          note="Expired subscriptions"
                          index={3}
                        />
                      </div>
                      <div className="overview-middle">
                        <section className="welcome-banner">
                          <div>
                            <span className="eyebrow">
                              A LITTLE SUPPORT GOES A LONG WAY
                            </span>
                            <h2>
                              The next chapter starts
                              <br />
                              with a new business.
                            </h2>
                            <p>
                              Create a workspace, hand over the keys,
                              <br />
                              and give another shop room to grow.
                            </p>
                            <button
                              className="button"
                              onClick={() => setAdd(true)}
                              disabled={!plans.length}
                            >
                              Welcome a business <ArrowUpRight size={16} />
                            </button>
                          </div>
                          <div className="banner-art" aria-hidden="true">
                            <div className="banner-orbit" />
                            <div className="banner-shop">
                              <Store size={66} strokeWidth={1.1} />
                            </div>
                            <span className="banner-star">✦</span>
                            <span className="banner-plus">+</span>
                          </div>
                        </section>
                        <section className="health-card">
                          <div className="section-title">
                            <h3>Workspace health</h3>
                            <span className="mini-icon">
                              <ShieldCheck size={18} />
                            </span>
                          </div>
                          <div className="health-row">
                            <span>
                              <i className="health-dot green" />
                              Active businesses
                            </span>
                            <strong>{overview?.active ?? "—"}</strong>
                          </div>
                          <div className="health-row">
                            <span>
                              <i className="health-dot amber" />
                              Suspended businesses
                            </span>
                            <strong>{overview?.suspended ?? "—"}</strong>
                          </div>
                          <div className="health-row">
                            <span>
                              <i className="health-dot blue" />
                              Expired subscriptions
                            </span>
                            <strong>
                              {overview?.expired_subscriptions ?? "—"}
                            </strong>
                          </div>
                          <button
                            className="text-button"
                            onClick={() => navigate("subscriptions")}
                          >
                            Manage subscriptions <ArrowRight size={15} />
                          </button>
                        </section>
                      </div>
                      <section className="panel">
                        <div className="panel-heading">
                          <div>
                            <h3>Recently welcomed</h3>
                            <p>The newest businesses in your community.</p>
                          </div>
                          <button
                            className="text-button"
                            onClick={() => navigate("businesses")}
                          >
                            View all businesses <ArrowRight size={15} />
                          </button>
                        </div>
                        {loading && !overview ? (
                          <div className="table-skeleton">
                            {[0, 1, 2].map((i) => (
                              <div className="skeleton" key={i} />
                            ))}
                          </div>
                        ) : overview?.recentBusinesses.length ? (
                          <BusinessTable
                            items={overview.recentBusinesses}
                            subscription={setSubscription}
                            status={setStatus}
                            edit={setEditing}
                          />
                        ) : (
                          !error && (
                            <Empty
                              title="Your community starts here"
                              action={
                                <button
                                  className="button secondary"
                                  onClick={() => setAdd(true)}
                                  disabled={!plans.length}
                                >
                                  <Plus size={16} /> Add your first business
                                </button>
                              }
                            >
                              Once you create a business, it will appear here.
                              No sample numbers. Just your real progress.
                            </Empty>
                          )
                        )}
                      </section>
                    </>
                  ) : view === "activity" ? (
                    <section className="panel">
                      <div className="panel-heading">
                        <div>
                          <h3>Platform activity</h3>
                          <p>A traceable history of administrative changes.</p>
                        </div>
                        <span className="label-tag">
                          <ShieldCheck size={13} /> Audit trail
                        </span>
                      </div>
                      {loading ? (
                        <div className="loading-panel">
                          <Spinner /> Loading activity
                        </div>
                      ) : activity?.items.length ? (
                        <>
                          <div className="activity-list">
                            {activity.items.map((a) => (
                              <div key={a.id} className="activity-item">
                                <span className="activity-icon">
                                  <Activity size={17} />
                                </span>
                                <div>
                                  <strong>
                                    {a.action
                                      .toLowerCase()
                                      .replaceAll("_", " ")}
                                  </strong>
                                  <p>
                                    {a.business_name || "Account security"}{" "}
                                    <span>·</span> {a.actor_name}
                                  </p>
                                </div>
                                <time>
                                  {date(a.created_at)}
                                  <small>
                                    {new Date(a.created_at).toLocaleTimeString(
                                      "en-PK",
                                      { hour: "2-digit", minute: "2-digit" },
                                    )}
                                  </small>
                                </time>
                              </div>
                            ))}
                          </div>
                          <Pager
                            page={page}
                            total={activity.total}
                            size={20}
                            change={setPage}
                          />
                        </>
                      ) : (
                        <Empty title="A clean slate">
                          Administrative actions will appear here as your
                          platform grows.
                        </Empty>
                      )}
                    </section>
                  ) : (
                    <>
                      {view === "subscriptions" && (
                        <div className="plans-grid">
                          {plans.map((p, i) => (
                            <div
                              className={`plan-card plan-card-${i}`}
                              key={p.id}
                            >
                              <span className="eyebrow muted">{p.name}</span>
                              <h2>
                                {money(p.monthly_price)}
                                <small>/ month</small>
                              </h2>
                              <p>
                                <Check size={14} /> {p.max_branches}{" "}
                                {p.max_branches === 1 ? "branch" : "branches"}
                                <span>·</span>
                                <Check size={14} /> {p.max_devices} devices
                              </p>
                              <span className="plan-footnote">
                                Plan limits recorded; enforcement coming in
                                Phase 2
                              </span>
                            </div>
                          ))}
                        </div>
                      )}
                      <section className="panel">
                        <div className="panel-heading">
                          <div>
                            <h3>
                              {view === "subscriptions"
                                ? "Business subscriptions"
                                : "All businesses"}
                            </h3>
                            <p>
                              {businesses?.total ?? "—"} businesses in your
                              workspace
                            </p>
                          </div>
                          <span className="label-tag">
                            <Users size={13} /> Your community
                          </span>
                        </div>
                        <div className="table-toolbar">
                          <div className="search-input">
                            <Search size={17} />
                            <input
                              value={search}
                              onChange={(e) => setSearch(e.target.value)}
                              placeholder="Search businesses or owners…"
                              aria-label="Search businesses"
                            />
                            {search && (
                              <button
                                className="icon-button"
                                onClick={() => setSearch("")}
                                aria-label="Clear search"
                              >
                                <X size={14} />
                              </button>
                            )}
                          </div>
                          <div className="toolbar-filters">
                            <select
                              aria-label="Filter businesses"
                              value={filter}
                              onChange={(e) => {
                                setFilter(e.target.value);
                                setPage(1);
                              }}
                            >
                              <option value="ALL">All statuses</option>
                              <option value="ACTIVE">Active</option>
                              <option value="SUSPENDED">Suspended</option>
                              <option value="EXPIRED">
                                Expired subscription
                              </option>
                            </select>
                            <select
                              aria-label="Sort businesses"
                              value={sort}
                              onChange={(e) => {
                                setSort(e.target.value);
                                setPage(1);
                              }}
                            >
                              <option value="created">Newest first</option>
                              <option value="name">Name A–Z</option>
                              <option value="expiry">Expiring first</option>
                            </select>
                          </div>
                        </div>
                        {loading ? (
                          <div className="loading-panel">
                            <Spinner /> Loading businesses
                          </div>
                        ) : businesses?.items.length ? (
                          <BusinessTable
                            items={businesses.items}
                            subscription={setSubscription}
                            status={setStatus}
                            edit={setEditing}
                          />
                        ) : (
                          <Empty
                            title={
                              query || filter !== "ALL"
                                ? "No matching businesses"
                                : "Room for your first business"
                            }
                          >
                            {query || filter !== "ALL"
                              ? "Try a different search or status filter."
                              : "Add a business to give its owner a secure workspace."}
                          </Empty>
                        )}
                        {businesses && (
                          <Pager
                            page={page}
                            total={businesses.total}
                            size={12}
                            change={setPage}
                          />
                        )}
                      </section>
                    </>
                  )}
                </>
              ) : owner ? (
                <>
                  <section className="panel owner-panel">
                    <span className="empty-icon">
                      <Store size={28} />
                    </span>
                    <div>
                      <span className="eyebrow muted">YOUR WORKSPACE</span>
                      <h2>{String(owner.name)}</h2>
                      <p>
                        {String(owner.category)} · {String(owner.contact)}
                      </p>
                    </div>
                    <span className="status-pill active">
                      <span className="tiny-dot" /> Active
                    </span>
                  </section>
                  <div className="owner-grid">
                    <section className="panel owner-details">
                      <h3>Your subscription</h3>
                      <strong>{String(owner.plan_name)}</strong>
                      <p>Expires {date(String(owner.expires_at))}</p>
                      <span className="label-tag">
                        {new Date(String(owner.expires_at)) > now
                          ? "Within subscription period"
                          : "Expired — contact administrator"}
                      </span>
                    </section>
                    <section className="panel owner-details">
                      <h3>Your branches</h3>
                      {(owner.branches as { id: string; name: string }[]).map(
                        (b) => (
                          <div className="branch-row" key={b.id}>
                            <Building2 size={18} />
                            <strong>{b.name}</strong>
                          </div>
                        ),
                      )}
                    </section>
                  </div>
                  <div className="phase-note">
                    <ShieldCheck size={20} />
                    <div>
                      <strong>Your foundation is ready.</strong>
                      <p>
                        Business registration and secure access are available.
                        Products, billing, financial reports, and offline
                        checkout are not yet implemented. No simulated sales or
                        inventory are shown.
                      </p>
                    </div>
                  </div>
                </>
              ) : (
                loading && (
                  <div className="loading-panel">
                    <Spinner /> Loading your business
                  </div>
                )
              )}
              <footer className="console-footer">
                <span>Smart business. Simple management.</span>
                <span>
                  <LockKeyhole size={12} /> Smart Dukaan POS <span>·</span>{" "}
                  Foundation release
                </span>
              </footer>
            </motion.div>
          </AnimatePresence>
        </main>
      </div>
      <AnimatePresence>
        {editing && (
          <BusinessEditDialog
            business={editing}
            close={closeEditing}
            saved={() => {
              saved();
              notify({ message: "Business details updated." });
            }}
          />
        )}
        {add && (
          <BusinessDialog
            plans={plans}
            close={closeAdd}
            saved={saved}
            notify={notify}
          />
        )}{" "}
        {subscription && (
          <SubscriptionDialog
            business={subscription}
            plans={plans}
            close={closeSubscription}
            saved={() => {
              saved();
              notify({ message: "Subscription updated successfully." });
            }}
          />
        )}
        {status && (
          <StatusDialog
            business={status}
            close={closeStatus}
            saved={() => {
              saved();
              notify({ message: "Business status updated." });
            }}
          />
        )}
      </AnimatePresence>
    </div>
  );
}
