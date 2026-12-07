import { describe, it, expect, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import App from "./App";
import { rememberIdentity, offlineIdentity } from "./features/retail/offline";
const response = (data: unknown, status = 200) =>
  new Response(JSON.stringify(data), { status });
const admin = {
  id: "admin",
  name: "Admin",
  email: "admin@example.test",
  role: "SUPER_ADMIN",
  businessId: null,
  mustChangePassword: false,
  csrfToken: "csrf",
};
const overview = {
  total: 0,
  active: 0,
  suspended: 0,
  active_subscriptions: 0,
  expired_subscriptions: 0,
  recentBusinesses: [],
};
describe("workspace access", () => {
  it("shows invitation-only sign in to unauthenticated users", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(response({ message: "Sign in" }, 401)),
    );
    render(<App />);
    expect(
      await screen.findByRole("heading", { name: "Welcome back." }),
    ).toBeInTheDocument();
    expect(
      screen.getByText("Access is by invitation only."),
    ).toBeInTheDocument();
    expect(screen.queryByText("Total businesses")).not.toBeInTheDocument();
  });
  it("toggles password visibility accessibly", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(response({}, 401)));
    render(<App />);
    await screen.findByRole("heading", { name: "Welcome back." });
    const input = screen.getByLabelText("Password");
    expect(input).toHaveAttribute("type", "password");
    fireEvent.click(screen.getByRole("button", { name: "Show password" }));
    expect(input).toHaveAttribute("type", "text");
  });
  it("requires replacement of temporary credentials before console access", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue(response({ ...admin, mustChangePassword: true })),
    );
    render(<App />);
    expect(
      await screen.findByRole("heading", { name: "First, a little security." }),
    ).toBeInTheDocument();
    expect(screen.queryByText("Total businesses")).not.toBeInTheDocument();
  });
  it("renders database zero values without inventing businesses", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockImplementation((url: string) =>
          Promise.resolve(
            response(
              url.endsWith("/auth/me")
                ? admin
                : url.endsWith("/overview")
                  ? overview
                  : [],
            ),
          ),
        ),
    );
    render(<App />);
    expect(
      await screen.findByText("Your community starts here"),
    ).toBeInTheDocument();
    expect(screen.getByText("Total businesses")).toBeInTheDocument();
    expect(screen.queryByText(/Al-Madina/)).not.toBeInTheDocument();
  });
  it("keeps the owner out of the administrator console", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation((url: string) =>
        Promise.resolve(
          response(
            url.endsWith("/branches")
              ? []
              : url.endsWith("/auth/me")
                ? { ...admin, role: "OWNER", businessId: "business" }
                : {
                    name: "My real shop",
                    category: "Grocery",
                    contact: "03000000000",
                    plan_name: "Essential",
                    expires_at: "2027-12-31T00:00:00Z",
                    branches: [],
                  },
          ),
        ),
      ),
    );
    render(<App />);
    expect(await screen.findByText("My real shop")).toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: "Businesses" }),
    ).not.toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: "Point of sale" }),
    ).toBeInTheDocument();
  });
  it("submits real sign-in fields and surfaces server rejection", async () => {
    const fetcher = vi
      .fn()
      .mockImplementation((_url: string, options: RequestInit) =>
        Promise.resolve(
          response(
            {
              message:
                options?.method === "POST"
                  ? "Email or password is incorrect."
                  : "Sign in",
            },
            401,
          ),
        ),
      );
    vi.stubGlobal("fetch", fetcher);
    render(<App />);
    await screen.findByRole("heading", { name: "Welcome back." });
    fireEvent.change(screen.getByLabelText("Email address"), {
      target: { value: "owner@example.test" },
    });
    fireEvent.change(screen.getByLabelText("Password"), {
      target: { value: "incorrect" },
    });
    fireEvent.submit(
      screen
        .getByRole("button", { name: "Sign in to your workspace" })
        .closest("form")!,
    );
    await waitFor(() =>
      expect(screen.getByRole("alert")).toHaveTextContent(
        "Email or password is incorrect.",
      ),
    );
    expect(fetcher).toHaveBeenCalledWith(
      "/api/v1/auth/login",
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({
          email: "owner@example.test",
          password: "incorrect",
        }),
      }),
    );
  });
  it("does not restore a cached identity after the server has rejected its session", async () => {
    await rememberIdentity({
      ...admin,
      id: "revoked-owner",
      role: "OWNER",
      businessId: "revoked-business",
    });
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(response({ message: "Session revoked" }, 401)),
    );
    render(<App />);
    await screen.findByRole("heading", { name: "Welcome back." });
    expect(await offlineIdentity()).toBeNull();
  });
});
