import { describe, it, expect, vi } from "vitest";
import type { User } from "../../api";
import type { Product, SaleRequest, CartLine } from "./model";
import { cartTotals, provisionalReceipt } from "./model";
import {
  cache,
  cached,
  enqueue,
  queueFor,
  scopeFor,
  synchronize,
  rememberIdentity,
  offlineIdentity,
} from "./offline";
import type { QueuedSale } from "./offline";
import { escPos, writeUsbBytes } from "./escpos";
const product: Product = {
  id: "rice",
  name: "Rice",
  sku: "R1",
  barcode: "123",
  unit: "kg",
  selling_price: 99.95,
  purchase_price: 60,
  tax_rate: 17,
  quantity: 10,
  minimum_stock: 2,
  version: 1,
  category_id: null,
  brand_id: null,
  parent_id: null,
  attributes: {},
};
const cart: CartLine[] = [{ product, quantity: "1.125", discount: "5.00" }];
const user = (): User => ({
  id: crypto.randomUUID(),
  businessId: crypto.randomUUID(),
  name: "Owner",
  email: "owner@example.test",
  role: "OWNER",
  mustChangePassword: false,
  csrfToken: "token",
});
function entry(u: User): QueuedSale {
  const id = crypto.randomUUID(),
    request: SaleRequest = {
      branchId: "main",
      customerId: null,
      deviceId: "device",
      occurredAt: new Date().toISOString(),
      items: [
        {
          productId: product.id,
          quantity: "1.125",
          discount: "5.00",
          expectedPrice: "99.95",
          expectedTaxRate: "17",
        },
      ],
      payments: [{ method: "CASH", amount: "125.70" }],
    };
  return {
    id,
    scope: scopeFor(u, "main"),
    userId: u.id,
    businessId: u.businessId!,
    branchId: "main",
    request,
    receipt: provisionalReceipt(id, request, cart, "Shop", "Owner"),
    state: "pending",
    attempts: 0,
    error: "",
    createdAt: new Date().toISOString(),
    retryAt: 0,
  };
}
describe("billing decimals", () => {
  it("matches server quantity, discount, tax and rounding semantics", () => {
    const total = cartTotals(cart);
    expect(total.subtotal.toFixed(2)).toBe("112.44");
    expect(total.tax.toFixed(2)).toBe("18.26");
    expect(total.total.toFixed(2)).toBe("125.70");
  });
  it("rejects excessive discounts and invalid quantity precision", () => {
    expect(() => cartTotals([{ ...cart[0], discount: "200" }])).toThrow();
    expect(() => cartTotals([{ ...cart[0], quantity: "0.0001" }])).toThrow();
  });
  it("does not generate control characters from untrusted printer text", () => {
    const bytes = escPos("Shop\x1b\x70\x00");
    const text = new TextDecoder().decode(bytes);
    expect(text).toContain("Shop?p?");
    expect(bytes[0]).toBe(27);
  });
});
describe("USB transport contract (mock, not physical hardware)", () => {
  it("retries short successful writes without dropping receipt bytes", async () => {
    const sent: number[] = [];
    await writeUsbBytes(
      async (bytes) => {
        const n = Math.min(3, bytes.length);
        sent.push(...bytes.slice(0, n));
        return { status: "ok", bytesWritten: n };
      },
      new Uint8Array([1, 2, 3, 4, 5, 6, 7]),
    );
    expect(sent).toEqual([1, 2, 3, 4, 5, 6, 7]);
  });
  it("rejects stalled printer writes instead of hanging or reporting success", async () => {
    await expect(
      writeUsbBytes(
        async () => ({ status: "ok", bytesWritten: 0 }),
        new Uint8Array([1]),
      ),
    ).rejects.toThrow("no progress");
  });
});
describe("durable offline queue", () => {
  it("survives module/application restart with unchanged idempotency payload", async () => {
    const u = user(),
      e = entry(u);
    await enqueue(e, [product]);
    vi.resetModules();
    const storage = await import("./offline");
    const restored = (await storage.queueFor(u))[0];
    expect(restored.request).toEqual(e.request);
    expect(restored.id).toBe(e.id);
    expect(restored.state).toBe("pending");
  });
  it("keeps one local record when enqueue is retried", async () => {
    const u = user(),
      e = entry(u);
    await enqueue(e, [product]);
    await enqueue(e, [product]);
    expect(await queueFor(u)).toHaveLength(1);
  });
  it("atomically prevents over-reserving the cached local stock projection", async () => {
    const u = user(),
      first = entry(u),
      second = entry(u);
    await enqueue(first, [{ ...product, quantity: 2 }]);
    await expect(
      enqueue(second, [{ ...product, quantity: 2 }]),
    ).rejects.toThrow("projection");
    expect(await queueFor(u)).toHaveLength(1);
  });
  it("isolates cached data and queue entries between users and businesses", async () => {
    const a = user(),
      b = user();
    await enqueue(entry(a), [product]);
    await cache(scopeFor(a, "main"), [product]);
    expect(await queueFor(b)).toHaveLength(0);
    expect(await cached(scopeFor(b, "main"))).toBeUndefined();
  });
  it("retains conflicts rather than overwriting or deleting transactions", async () => {
    const u = user(),
      e = entry(u);
    await enqueue(e, [product]);
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockImplementation((url: string) =>
          Promise.resolve(
            new Response(
              JSON.stringify(
                url.endsWith("/auth/me")
                  ? u
                  : { message: "Insufficient stock" },
              ),
              { status: url.endsWith("/auth/me") ? 200 : 409 },
            ),
          ),
        ),
    );
    await synchronize(u, true);
    const stored = (await queueFor(u))[0];
    expect(stored.state).toBe("conflict");
    expect(stored.error).toBe("Insufficient stock");
    expect(stored.request).toEqual(e.request);
  });
  it("stores server acknowledgement and retains the local audit copy", async () => {
    const u = user(),
      e = entry(u);
    await enqueue(e, [product]);
    const fetcher = vi.fn().mockImplementation((url: string) =>
      Promise.resolve(
        new Response(
          JSON.stringify(
            url.endsWith("/auth/me")
              ? u
              : {
                  id: e.id,
                  invoice_number: "SD-SERVER-1",
                  total: 125.7,
                  paid: 125.7,
                },
          ),
        ),
      ),
    );
    vi.stubGlobal("fetch", fetcher);
    await synchronize(u, true);
    const stored = (await queueFor(u))[0];
    expect(stored.state).toBe("acknowledged");
    expect(stored.ack?.invoice_number).toBe("SD-SERVER-1");
    expect(stored.ack?.provisional).toBe(false);
    expect(stored.receipt.provisional).toBe(true);
    expect(fetcher).toHaveBeenCalledWith(
      "/api/v1/sync/sales",
      expect.objectContaining({
        headers: expect.objectContaining({ "Idempotency-Key": e.id }),
      }),
    );
    await synchronize(u, true);
    expect(
      fetcher.mock.calls.filter(([path]) => path === "/api/v1/sync/sales"),
    ).toHaveLength(1);
  });
  it("will not upload another cashier’s queue under the current identity", async () => {
    const a = user(),
      b = user(),
      e = entry(a);
    await enqueue(e, [product]);
    const fetcher = vi.fn().mockResolvedValue(new Response(JSON.stringify(b)));
    vi.stubGlobal("fetch", fetcher);
    await expect(synchronize(a, true)).rejects.toThrow("original cashier");
    expect(fetcher).toHaveBeenCalledTimes(1);
    expect((await queueFor(a))[0].state).toBe("pending");
  });
  it("clears stale offline access when a privileged or temporary identity signs in", async () => {
    const u = user();
    await rememberIdentity(u);
    expect((await offlineIdentity())?.id).toBe(u.id);
    await rememberIdentity({ ...u, mustChangePassword: true });
    expect(await offlineIdentity()).toBeNull();
    await rememberIdentity(u);
    await rememberIdentity({ ...u, role: "SUPER_ADMIN" });
    expect(await offlineIdentity()).toBeNull();
  });
  it("retains multiple failed uploads and recovers each with the original UUID", async () => {
    const u = user(),
      a = entry(u),
      b = entry(u);
    await enqueue(a, [product]);
    await enqueue(b, [product]);
    let fail = true;
    const fetcher = vi
      .fn()
      .mockImplementation((url: string) =>
        Promise.resolve(
          new Response(
            JSON.stringify(
              url.endsWith("/auth/me")
                ? u
                : fail
                  ? { message: "Upstream unavailable" }
                  : { invoice_number: "ACK" },
            ),
            { status: url.endsWith("/auth/me") || !fail ? 200 : 503 },
          ),
        ),
      );
    vi.stubGlobal("fetch", fetcher);
    await synchronize(u, true);
    expect((await queueFor(u)).map((q) => q.state)).toEqual([
      "pending",
      "pending",
    ]);
    for (const original of [a, b])
      expect(
        (await queueFor(u)).find((q) => q.id === original.id)?.request,
      ).toEqual(original.request);
    fail = false;
    await synchronize(u, true);
    expect((await queueFor(u)).every((q) => q.state === "acknowledged")).toBe(
      true,
    );
    for (const id of [a.id, b.id])
      expect(
        fetcher.mock.calls.filter(
          ([url, options]) =>
            url.endsWith("/sync/sales") &&
            options.headers["Idempotency-Key"] === id,
        ),
      ).toHaveLength(2);
  });
});
