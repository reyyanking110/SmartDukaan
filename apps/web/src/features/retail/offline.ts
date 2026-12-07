import { openDB } from "idb";
import type { DBSchema } from "idb";
import { api, ApiError, setCsrf } from "../../api";
import type { User } from "../../api";
import type { Product, SaleRequest, Receipt } from "./model";
export type QueuedSale = {
  id: string;
  scope: string;
  businessId: string;
  userId: string;
  branchId: string;
  request: SaleRequest;
  receipt: Receipt;
  state: "pending" | "conflict" | "blocked" | "acknowledged";
  attempts: number;
  error: string;
  createdAt: string;
  retryAt: number;
  ack?: Receipt;
};
interface Store extends DBSchema {
  cache: { key: string; value: { key: string; data: unknown; at: number } };
  queue: { key: string; value: QueuedSale };
  identity: { key: string; value: { key: string; user: User; at: number } };
}
const db = () =>
  openDB<Store>("smart-dukaan", 1, {
    upgrade(db) {
      db.createObjectStore("cache", { keyPath: "key" });
      db.createObjectStore("queue", { keyPath: "id" });
      db.createObjectStore("identity", { keyPath: "key" });
    },
  });
export const scopeFor = (user: User, branch: string) =>
  `${user.businessId}:${user.id}:${branch}`;
export async function cache<T>(key: string, data: T) {
  await (await db()).put("cache", { key, data, at: Date.now() });
}
export async function cached<T>(key: string): Promise<T | undefined> {
  return (await (await db()).get("cache", key))?.data as T | undefined;
}
export async function rememberIdentity(user: User) {
  if (user.role === "SUPER_ADMIN" || user.mustChangePassword) {
    await forgetIdentity();
    return;
  }
  if (user.role !== "SUPER_ADMIN" && !user.mustChangePassword)
    await (
      await db()
    ).put("identity", {
      key: "last",
      user: { ...user, csrfToken: "" },
      at: Date.now(),
    });
}
export async function offlineIdentity() {
  const value = await (await db()).get("identity", "last");
  return value && Date.now() - value.at < 12 * 60 * 60 * 1000
    ? value.user
    : null;
}
export async function forgetIdentity() {
  await (await db()).delete("identity", "last");
}
export async function queueFor(user: User) {
  return (await (await db()).getAll("queue"))
    .filter((q) => q.userId === user.id && q.businessId === user.businessId)
    .sort((a, b) => a.createdAt.localeCompare(b.createdAt));
}
export async function enqueue(entry: QueuedSale, products: Product[]) {
  const database = await db(),
    tx = database.transaction("queue", "readwrite"),
    all = await tx.store.getAll();
  if (await tx.store.get(entry.id)) {
    await tx.done;
    return;
  }
  for (const item of entry.request.items) {
    const p = products.find((p) => p.id === item.productId);
    const reserved = all
      .filter((q) => q.scope === entry.scope && q.state !== "acknowledged")
      .reduce(
        (n, q) =>
          n +
          q.request.items
            .filter((i) => i.productId === item.productId)
            .reduce((n, i) => n + Number(i.quantity), 0),
        0,
      );
    if (
      !p ||
      Number(item.quantity) + reserved > Number(p.quantity) + 0.0000001
    ) {
      tx.abort();
      await tx.done.catch(() => {});
      throw new Error(
        "The cached stock projection is insufficient. Refresh stock or review pending transactions.",
      );
    }
  }
  await tx.store.add(entry);
  await tx.done;
  window.dispatchEvent(new Event("dukaan-queue"));
}
let syncing = false;
export async function synchronize(user: User, force = false) {
  if (syncing || !navigator.onLine) return;
  syncing = true;
  try {
    const current = await api<User>("/auth/me");
    if (current.id !== user.id || current.businessId !== user.businessId)
      throw new Error(
        "Sign in as the original cashier to synchronize these transactions.",
      );
    setCsrf(current.csrfToken);
    for (const entry of await queueFor(user)) {
      if (
        entry.state === "acknowledged" ||
        (!force && entry.retryAt > Date.now())
      )
        continue;
      try {
        const ack = await api<Receipt>("/sync/sales", {
          method: "POST",
          headers: { "Idempotency-Key": entry.id },
          body: JSON.stringify(entry.request),
        });
        entry.state = "acknowledged";
        entry.ack = { ...entry.receipt, ...ack, provisional: false };
        entry.error = "";
        entry.retryAt = 0;
      } catch (e) {
        entry.attempts++;
        entry.error = (e as Error).message;
        entry.state =
          e instanceof ApiError && e.status === 409
            ? "conflict"
            : e instanceof ApiError && (e.status === 401 || e.status === 403)
              ? "blocked"
              : "pending";
        if (e instanceof ApiError && e.status === 400) entry.state = "conflict";
        entry.retryAt =
          Date.now() +
          Math.min(300000, 1000 * 2 ** Math.min(entry.attempts, 8));
      }
      await (await db()).put("queue", entry);
      window.dispatchEvent(new Event("dukaan-queue"));
      if (entry.state === "blocked") break;
    }
  } finally {
    syncing = false;
  }
}
export async function deviceId(user: User) {
  const key = `device:${user.businessId}:${user.id}`;
  let id = await cached<string>(key);
  if (!id) {
    id = crypto.randomUUID();
    await cache(key, id);
  }
  return id;
}
export async function registerDevice(user: User) {
  const id = await deviceId(user);
  await api("/devices", {
    method: "POST",
    body: JSON.stringify({
      id,
      name: `Web · ${navigator.platform || "device"}`,
    }),
  });
  await cache(`registered:${user.businessId}:${user.id}`, true);
  return id;
}
export async function hasRegisteredDevice(user: User) {
  return cached<boolean>(`registered:${user.businessId}:${user.id}`);
}
