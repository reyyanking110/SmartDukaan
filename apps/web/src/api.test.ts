import { describe, it, expect, vi, beforeEach } from "vitest";
import { api, setCsrf, money } from "./api";
beforeEach(() => setCsrf(""));
describe("API transport", () => {
  it("sends cookies and the server-issued CSRF token to relative APIs", async () => {
    const fetcher = vi.fn().mockResolvedValue(new Response('{"ok":true}'));
    vi.stubGlobal("fetch", fetcher);
    setCsrf("server-issued-token");
    await expect(
      api("/admin/businesses", { method: "POST", body: "{}" }),
    ).resolves.toEqual({ ok: true });
    expect(fetcher).toHaveBeenCalledWith(
      "/api/v1/admin/businesses",
      expect.objectContaining({
        credentials: "same-origin",
        headers: expect.objectContaining({
          "X-CSRF-Token": "server-issued-token",
        }),
      }),
    );
  });
  it("does not swallow permission errors", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue(
          new Response('{"message":"Not authorized"}', { status: 403 }),
        ),
    );
    await expect(api("/admin/overview")).rejects.toMatchObject({
      message: "Not authorized",
      status: 403,
    });
  });
  it("accepts empty successful responses", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(new Response(null, { status: 204 })),
    );
    await expect(
      api("/auth/logout", { method: "POST" }),
    ).resolves.toBeUndefined();
  });
  it("reports an unavailable upstream instead of simulating data", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(new Response("Bad gateway", { status: 502 })),
    );
    await expect(api("/auth/me")).rejects.toThrow("API is unavailable");
  });
  it("reports a network failure", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockRejectedValue(new TypeError("Failed to fetch")),
    );
    await expect(api("/auth/me")).rejects.toMatchObject({ status: 0 });
  });
  it("formats Pakistani rupees", () => {
    expect(money(1499)).toContain("1,499");
    expect(money(1499)).toContain("Rs");
  });
});
