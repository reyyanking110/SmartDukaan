import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { chromium as playwright } from "@playwright/test";
import chromium from "@sparticuz/chromium";
import { mkdir } from "node:fs/promises";
let browser;
const base = process.env.BROWSER_TEST_URL || "http://127.0.0.1:5173";
before(async () => {
  browser = await playwright.launch({
    executablePath: await chromium.executablePath(),
    args: chromium.args.filter(
      (a) =>
        a !== "--disable-web-security" &&
        a !== "--allow-running-insecure-content",
    ),
    headless: true,
  });
  await mkdir(".cache/screenshots", { recursive: true });
});
after(async () => {
  await browser?.close();
});
const user = {
  id: "browser-owner",
  businessId: "browser-business",
  name: "Test Owner",
  email: "owner@example.test",
  role: "OWNER",
  mustChangePassword: false,
  csrfToken: "csrf-test",
};
const product = {
  id: "browser-rice",
  name: "Test Rice",
  sku: "RICE-001",
  barcode: "1234567890123",
  unit: "kg",
  selling_price: 100,
  purchase_price: 60,
  tax_rate: 10,
  minimum_stock: 2,
  quantity: 10,
  version: 1,
  attributes: {},
};
async function fixtures(page, state = { offline: false }) {
  await page.route("**/api/v1/**", async (route) => {
    if (state.offline) {
      await route.abort("internetdisconnected");
      return;
    }
    const path = new URL(route.request().url()).pathname;
    const value = path.endsWith("/auth/me")
      ? user
      : path.endsWith("/businesses/current")
        ? {
            name: "Browser test store",
            plan_name: "Business",
            expires_at: "2027-12-31T00:00:00Z",
          }
        : path.endsWith("/branches")
          ? [{ id: "main", name: "Main branch" }]
          : path.endsWith("/products")
            ? { items: [product], total: 1, page: 1, pageSize: 100 }
            : path.endsWith("/devices")
              ? route.request().method() === "GET"
                ? []
                : { id: "registered-device" }
              : path.endsWith("/sync/sales")
                ? {
                    id: "server-sale",
                    invoice_number: "SD-BROWSER-TEST",
                    subtotal: 100,
                    discount: 0,
                    tax: 10,
                    total: 110,
                    paid: 110,
                    outstanding: 0,
                    items: [
                      {
                        product_id: product.id,
                        name: product.name,
                        unit: "kg",
                        quantity: 1,
                        unit_price: 100,
                        discount: 0,
                        tax: 10,
                        total: 110,
                      },
                    ],
                  }
                : path.endsWith("/reports/summary")
                  ? {
                      sales: 0,
                      cogs: 0,
                      transactions: 0,
                      returned: 0,
                      net_sales: 0,
                      gross_profit: 0,
                      expenses: 0,
                      net_operating_result: 0,
                      inventory_valuation: 600,
                      cash_in_hand: 0,
                      customer_outstanding: 0,
                      supplier_outstanding: 0,
                      low_stock: 0,
                      stock_loss: 0,
                      purchases: 0,
                      daily: [],
                      best_sellers: [],
                    }
                  : [];
    await route.fulfill({ json: value });
  });
}
test("desktop sign-in is accessible and does not overflow", async () => {
  const page = await browser.newPage({
    viewport: { width: 1440, height: 1000 },
  });
  await page.route("**/api/v1/**", (r) =>
    r.fulfill({ status: 401, json: { message: "Sign in" } }),
  );
  await page.goto(base);
  await page.getByRole("heading", { name: "Welcome back." }).waitFor();
  assert.equal(await page.getByLabel("Email address").count(), 1);
  assert.ok(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  );
  await page.screenshot({
    animations: "disabled",
    path: ".cache/screenshots/sign-in-desktop.png",
    fullPage: true,
  });
  await page.close();
});
test("merchant desktop checkout uses durable queue and server acknowledgement", async () => {
  const page = await browser.newPage({
    viewport: { width: 1440, height: 1000 },
  });
  const errors = [];
  page.on("pageerror", (e) => errors.push(e.message));
  await fixtures(page);
  await page.goto(base);
  await page
    .getByRole("button", { name: "Point of sale", exact: true })
    .click();
  await page.getByRole("button", { name: /Test Rice/ }).waitFor();
  await page.screenshot({
    animations: "disabled",
    path: ".cache/screenshots/checkout-desktop.png",
    fullPage: true,
  });
  await page.getByRole("button", { name: /Test Rice/ }).click();
  await page.getByRole("button", { name: "Use exact total" }).click();
  await page.getByRole("button", { name: "Complete sale" }).click();
  await page.getByText("SD-BROWSER-TEST", { exact: true }).waitFor();
  await page.getByRole("button", { name: "Close dialog" }).click();
  await page.getByRole("button", { name: /Sync queue/ }).click();
  await page.getByText("acknowledged", { exact: true }).waitFor();
  const entries = await page.evaluate(
    () =>
      new Promise((resolve, reject) => {
        const request = indexedDB.open("smart-dukaan");
        request.onsuccess = () => {
          const db = request.result,
            tx = db.transaction("queue"),
            q = tx.objectStore("queue").getAll();
          q.onsuccess = () => resolve(q.result);
          q.onerror = () => reject(q.error);
        };
      }),
  );
  assert.equal(entries.length, 1);
  assert.equal(entries[0].state, "acknowledged");
  assert.deepEqual(errors, []);
  await page.close();
});
test("mobile navigation, catalog, and appearance remain usable", async () => {
  const page = await browser.newPage({
    viewport: { width: 390, height: 844 },
    isMobile: true,
    deviceScaleFactor: 1,
  });
  await fixtures(page);
  await page.goto(base);
  await page.getByRole("button", { name: "Open navigation" }).click();
  await page
    .getByRole("button", { name: "Products & inventory", exact: true })
    .click();
  await page.getByText("Test Rice", { exact: true }).waitFor();
  await page.waitForFunction(
    () => document.querySelector(".sidebar").getBoundingClientRect().right <= 0,
  );
  await page.screenshot({
    animations: "disabled",
    path: ".cache/screenshots/products-mobile.png",
    fullPage: true,
  });
  assert.ok(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  );
  await page.getByRole("button", { name: "Open navigation" }).click();
  await page
    .getByRole("button", { name: "Dark appearance", exact: true })
    .click();
  assert.equal(
    await page.evaluate(() => document.documentElement.dataset.theme),
    "dark",
  );
  await page.close();
});

test(
  "production PWA recovers an offline invoice after page restart, then acknowledges it once",
  { skip: !base.includes(":4173") },
  async () => {
    const context = await browser.newContext({
        viewport: { width: 1280, height: 900 },
      }),
      page = await context.newPage(),
      state = { offline: false };
    page.on("pageerror", (e) => console.log("PWA ERROR", e.message));
    let uploads = 0;
    page.on("request", (r) => {
      if (r.url().endsWith("/sync/sales") && r.method() === "POST") uploads++;
    });
    await fixtures(page, state);
    await page.goto(base);
    await page
      .getByRole("button", { name: "Point of sale", exact: true })
      .click();
    await page.getByRole("button", { name: /Test Rice/ }).waitFor();
    await page
      .getByRole("button", { name: "Workspace & hardware", exact: true })
      .click();
    await page.getByRole("button", { name: "Register this browser" }).click();
    await page.getByText("Browser registered for offline billing.").waitFor();
    await page.evaluate(() => navigator.serviceWorker.ready);
    await page.reload();
    await page
      .getByRole("button", { name: "Point of sale", exact: true })
      .click();
    await page.getByRole("button", { name: /Test Rice/ }).waitFor();
    state.offline = true;
    await context.setOffline(true);
    await page.getByRole("button", { name: /Test Rice/ }).click();
    await page.getByRole("button", { name: "Use exact total" }).click();
    await page.getByRole("button", { name: "Save provisional sale" }).click();
    await page.getByRole("heading", { name: "Provisional receipt" }).waitFor();
    await page.getByRole("button", { name: "Close dialog" }).click();
    await page.reload();
    await page
      .getByRole("button", { name: /Sync queue/ })
      .waitFor({ timeout: 8000 })
      .catch(async (e) => {
        console.log("OFFLINE BODY", await page.locator("body").innerText());
        console.log(
          "CONTROL",
          await page.evaluate(async () => ({
            controller: !!navigator.serviceWorker.controller,
            cache: typeof caches,
            keys: await caches.keys(),
            files: await Promise.all(
              (await caches.keys()).map(async (n) =>
                (await (await caches.open(n)).keys()).map((r) => r.url),
              ),
            ),
          })),
        );
        await page.screenshot({
          path: ".cache/screenshots/offline-failure.png",
        });
        throw e;
      });
    await page.getByRole("button", { name: /Sync queue/ }).click();
    await page.getByText("pending", { exact: true }).waitFor();
    state.offline = false;
    await context.setOffline(false);
    await page
      .getByRole("button", { name: "Synchronize", exact: true })
      .click();
    await page.getByText("acknowledged", { exact: true }).waitFor();
    assert.equal(
      await page.getByText("SD-BROWSER-TEST", { exact: true }).count(),
      1,
    );
    assert.equal(uploads, 1);
    await page
      .getByRole("button", { name: "Synchronize", exact: true })
      .click();
    assert.equal(uploads, 1);
    const cached = await page.evaluate(async () => {
      const names = await caches.keys();
      return (
        await Promise.all(
          names.map(async (name) =>
            (await (await caches.open(name)).keys()).map((r) => r.url),
          ),
        )
      ).flat();
    });
    assert.ok(cached.some((u) => u.endsWith("/index.html")));
    assert.ok(cached.every((u) => !u.includes("/api/")));
    await context.close();
  },
);
