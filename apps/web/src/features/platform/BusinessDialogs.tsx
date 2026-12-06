import { useState } from "react";
import type { FormEvent } from "react";
import { ArrowRight, Check, Clipboard, ShieldCheck } from "lucide-react";
import { api, money } from "../../api";
import type { Business, Plan } from "../../api";
import type { Notice } from "../../types";
import { Spinner, Alert, Modal } from "../../components/ui";

export function BusinessDialog({
  plans,
  close,
  saved,
  notify,
}: {
  plans: Plan[];
  close: () => void;
  saved: () => void;
  notify: (n: Notice) => void;
}) {
  const [minimumExpiry] = useState(() =>
    new Date(Date.now() + 86400000).toISOString().slice(0, 10),
  );
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [credentials, setCredentials] = useState<{
      email: string;
      temporaryPassword: string;
    } | null>(null);
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    setBusy(true);
    setError("");
    try {
      const input = Object.fromEntries(form);
      const result = await api<{ email: string; temporaryPassword: string }>(
        "/admin/businesses",
        {
          method: "POST",
          body: JSON.stringify({
            ...input,
            expiresAt: new Date(`${input.expiresAt}T23:59:59Z`).toISOString(),
          }),
        },
      );
      setCredentials(result);
      saved();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  async function copy() {
    try {
      await navigator.clipboard.writeText(
        `Email: ${credentials!.email}\nTemporary password: ${credentials!.temporaryPassword}`,
      );
      notify({
        message: "Login details copied. Share through a secure channel.",
      });
    } catch {
      notify({
        message:
          "Clipboard unavailable. Select and copy the credentials manually.",
        error: true,
      });
    }
  }
  return (
    <Modal
      title={credentials ? "A new beginning." : "Add a business"}
      subtitle={
        credentials
          ? "The workspace is ready for its owner."
          : "Set up their workspace. We’ll take care of the credentials."
      }
      close={close}
    >
      {credentials ? (
        <div className="credentials">
          <span className="success-circle">
            <Check size={30} />
          </span>
          <h3>Business created successfully</h3>
          <p>
            These temporary credentials are shown once. Share them securely with
            the owner. They must change their password at first sign-in.
          </p>
          <label>
            Owner email<code>{credentials.email}</code>
          </label>
          <label>
            Temporary password<code>{credentials.temporaryPassword}</code>
          </label>
          <button className="button secondary" onClick={copy}>
            <Clipboard size={16} /> Copy login details
          </button>
          <button className="button primary" onClick={close}>
            Done <Check size={16} />
          </button>
        </div>
      ) : (
        <form onSubmit={submit} className="business-form">
          <div className="form-section-title">
            <span>01</span> Business details
          </div>
          <label>
            Business name
            <input
              name="name"
              required
              maxLength={160}
              placeholder="e.g. Al-Madina General Store"
            />
          </label>
          <div className="form-grid">
            <label>
              Owner name
              <input
                name="ownerName"
                required
                maxLength={120}
                placeholder="Full name"
              />
            </label>
            <label>
              Contact number
              <input
                name="contact"
                type="tel"
                required
                maxLength={40}
                placeholder="03XX XXXXXXX"
              />
            </label>
          </div>
          <label>
            Owner email
            <input
              name="email"
              type="email"
              required
              maxLength={254}
              placeholder="owner@business.com"
            />
          </label>
          <div className="form-grid">
            <label>
              Business category
              <select name="category" required defaultValue="">
                <option value="" disabled>
                  Select category
                </option>
                {[
                  "Grocery",
                  "Clothing",
                  "Electronics",
                  "Pharmacy",
                  "General store",
                  "Other",
                ].map((c) => (
                  <option key={c}>{c}</option>
                ))}
              </select>
            </label>
            <label>
              Initial branch
              <input
                name="branchName"
                required
                maxLength={120}
                defaultValue="Main branch"
              />
            </label>
          </div>
          <div className="form-section-title">
            <span>02</span> Subscription
          </div>
          <div className="form-grid">
            <label>
              Subscription plan
              <select name="planId" required defaultValue="">
                <option value="" disabled>
                  Select a plan
                </option>
                {plans.map((p) => (
                  <option value={p.id} key={p.id}>
                    {p.name} · {money(p.monthly_price)}/mo
                  </option>
                ))}
              </select>
            </label>
            <label>
              Expires on
              <input
                name="expiresAt"
                type="date"
                min={minimumExpiry}
                required
              />
            </label>
          </div>
          <div className="info-box compact">
            <ShieldCheck size={17} />
            <span>
              A secure temporary password is generated automatically. No public
              registration.
            </span>
          </div>
          {error && <Alert>{error}</Alert>}
          <div className="modal-actions">
            <button type="button" className="button secondary" onClick={close}>
              Cancel
            </button>
            <button className="button primary" disabled={busy || !plans.length}>
              {busy ? (
                <Spinner />
              ) : (
                <>
                  Create business <ArrowRight size={16} />
                </>
              )}
            </button>
          </div>
        </form>
      )}
    </Modal>
  );
}
export function SubscriptionDialog({
  business,
  plans,
  close,
  saved,
}: {
  business: Business;
  plans: Plan[];
  close: () => void;
  saved: () => void;
}) {
  const [minimumExpiry] = useState(() =>
    new Date(Date.now() + 86400000).toISOString().slice(0, 10),
  );
  const [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError("");
    const form = new FormData(e.currentTarget);
    try {
      await api(`/admin/businesses/${business.id}/subscription`, {
        method: "PUT",
        body: JSON.stringify({
          planId: form.get("planId"),
          expiresAt: new Date(
            `${form.get("expiresAt")}T23:59:59Z`,
          ).toISOString(),
        }),
      });
      saved();
      close();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <Modal title="Manage subscription" subtitle={business.name} close={close}>
      <form className="business-form" onSubmit={submit}>
        <label>
          Plan
          <select name="planId" defaultValue={business.plan_id} required>
            {plans.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name} · {money(p.monthly_price)}/month
              </option>
            ))}
          </select>
        </label>
        <label>
          Expiry date
          <input
            type="date"
            name="expiresAt"
            defaultValue={business.expires_at.slice(0, 10)}
            min={minimumExpiry}
            required
          />
        </label>
        <div className="info-box">
          Subscription assignment does not record a payment or recognize
          revenue.
        </div>
        {error && <Alert>{error}</Alert>}
        <div className="modal-actions">
          <button type="button" className="button secondary" onClick={close}>
            Cancel
          </button>
          <button className="button primary" disabled={busy}>
            {busy ? <Spinner /> : "Save changes"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
export function StatusDialog({
  business,
  close,
  saved,
}: {
  business: Business;
  close: () => void;
  saved: () => void;
}) {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  const suspend = business.status === "ACTIVE";
  async function submit() {
    setBusy(true);
    try {
      await api(`/admin/businesses/${business.id}/status`, {
        method: "PATCH",
        body: JSON.stringify({ status: suspend ? "SUSPENDED" : "ACTIVE" }),
      });
      saved();
      close();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <Modal
      title={`${suspend ? "Suspend" : "Activate"} ${business.name}?`}
      subtitle={
        suspend
          ? "The owner and employees will lose access immediately. Existing sessions will be revoked."
          : "The owner and employees will be able to sign in again."
      }
      close={close}
    >
      {error && <Alert>{error}</Alert>}
      <div className="modal-actions">
        <button className="button secondary" onClick={close}>
          Cancel
        </button>
        <button
          className={`button ${suspend ? "danger" : "primary"}`}
          disabled={busy}
          onClick={submit}
        >
          {busy ? (
            <Spinner />
          ) : suspend ? (
            "Suspend business"
          ) : (
            "Activate business"
          )}
        </button>
      </div>
    </Modal>
  );
}

export function BusinessEditDialog({
  business,
  close,
  saved,
}: {
  business: Business;
  close: () => void;
  saved: () => void;
}) {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError("");
    const form = new FormData(e.currentTarget);
    try {
      await api(`/admin/businesses/${business.id}`, {
        method: "PUT",
        body: JSON.stringify(Object.fromEntries(form)),
      });
      saved();
      close();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <Modal
      title="Business details"
      subtitle="Keep the little details up to date."
      close={close}
    >
      <form className="business-form" onSubmit={submit}>
        <label>
          Business name
          <input
            name="name"
            defaultValue={business.name}
            maxLength={160}
            required
          />
        </label>
        <label>
          Owner name
          <input
            name="ownerName"
            defaultValue={business.owner_name}
            maxLength={120}
            required
          />
        </label>
        <div className="form-grid">
          <label>
            Contact number
            <input
              name="contact"
              type="tel"
              defaultValue={business.contact}
              maxLength={40}
              required
            />
          </label>
          <label>
            Category
            <input
              name="category"
              defaultValue={business.category}
              maxLength={80}
              required
            />
          </label>
        </div>
        <div className="info-box">
          Changing contact details does not change the owner’s login email or
          password. All changes are recorded in the audit log.
        </div>
        {error && <Alert>{error}</Alert>}
        <div className="modal-actions">
          <button type="button" className="button secondary" onClick={close}>
            Cancel
          </button>
          <button className="button primary" disabled={busy}>
            {busy ? <Spinner /> : "Save changes"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
