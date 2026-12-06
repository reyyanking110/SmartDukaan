import { useCallback, useState } from "react";
import type { FormEvent } from "react";
import { AnimatePresence, motion } from "framer-motion";
import {
  ArrowRight,
  ArrowUpRight,
  Check,
  CheckCheck,
  CircleHelp,
  LockKeyhole,
  ShieldCheck,
  ShoppingBag,
  Store,
} from "lucide-react";
import { api } from "../../api";
import type { User } from "../../api";
import {
  Logo,
  Spinner,
  Alert,
  Modal,
  PasswordField,
} from "../../components/ui";

export function SignIn({ onLogin }: { onLogin: (user: User) => void }) {
  const [year] = useState(() => new Date().getFullYear());
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [help, setHelp] = useState(false);
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    setBusy(true);
    setError("");
    try {
      onLogin(
        await api<User>("/auth/login", {
          method: "POST",
          body: JSON.stringify(Object.fromEntries(form)),
        }),
      );
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  const closeHelp = useCallback(() => setHelp(false), []);
  return (
    <div className="auth-shell">
      <section className="auth-story">
        <Logo />
        <motion.div
          className="story-content"
          initial={{ opacity: 0, y: 15 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.5 }}
        >
          <span className="eyebrow">
            <span className="tiny-dot" /> BUILT FOR YOUR EVERYDAY
          </span>
          <h1>
            Big ambitions.
            <br />
            Simple <span>beginnings.</span>
          </h1>
          <p>
            A little less complexity.
            <br />A lot more room for your business to grow.
          </p>
          <div className="store-illustration" aria-hidden="true">
            <div className="orbit orbit-one" />
            <div className="orbit orbit-two" />
            <div className="floating-check">
              <CheckCheck size={19} />
              <span>Every detail. In order.</span>
            </div>
            <div className="shop-drawing">
              <div className="shop-roof">
                <ShoppingBag size={19} />
                <span>your neighbourhood store</span>
              </div>
              <div className="awning">
                {[0, 1, 2, 3, 4, 5, 6].map((n) => (
                  <i key={n} />
                ))}
              </div>
              <div className="shop-front">
                <div className="shop-window">
                  <div />
                  <div />
                  <div />
                  <span>
                    GOOD THINGS
                    <br />
                    START HERE.
                  </span>
                </div>
                <div className="shop-door">
                  <span>OPEN</span>
                  <i />
                </div>
              </div>
              <div className="shop-step" />
            </div>
            <div className="floating-growth">
              <span className="growth-icon">
                <ArrowUpRight size={18} />
              </span>
              <div>
                <strong>Made for what’s next</strong>
                <small>One business. Endless possibilities.</small>
              </div>
            </div>
            <div className="illustration-floor" />
          </div>
          <div className="story-note">
            <ShieldCheck size={18} />
            <span>Your business, in good hands.</span>
          </div>
        </motion.div>
        <div className="story-footer">
          <span>SMART BUSINESS. SIMPLE MANAGEMENT.</span>
          <span>
            Made for Pakistan <span className="pak-dot">✦</span>
          </span>
        </div>
      </section>
      <section className="auth-main">
        <div className="auth-top">
          <span>New to Smart Dukaan?</span>
          <button className="text-button" onClick={() => setHelp(true)}>
            Let’s get you started <ArrowUpRight size={15} />
          </button>
        </div>
        <motion.div
          className="login-wrap"
          initial={{ opacity: 0, y: 12 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.4, delay: 0.1 }}
        >
          <div className="welcome-icon">
            <Store size={27} strokeWidth={1.6} />
            <span>✦</span>
          </div>
          <span className="eyebrow muted">YOUR BUSINESS STARTS HERE</span>
          <h2>Welcome back.</h2>
          <p className="login-description">
            A fresh day. A world of possibilities.
            <br />
            Sign in to your Smart Dukaan workspace.
          </p>
          <form onSubmit={submit} className="login-form">
            <label>
              Email address
              <input
                name="email"
                type="email"
                autoComplete="username"
                required
                maxLength={254}
                placeholder="you@yourbusiness.com"
              />
            </label>
            <PasswordField name="password" />
            <div className="login-form-note">
              <span>
                <LockKeyhole size={13} /> Secure, private workspace
              </span>
              <button
                type="button"
                className="text-button"
                onClick={() => setHelp(true)}
              >
                Need help?
              </button>
            </div>
            {error && <Alert>{error}</Alert>}
            <button className="button primary login-submit" disabled={busy}>
              {busy ? (
                <Spinner />
              ) : (
                <>
                  Sign in to your workspace <ArrowRight size={17} />
                </>
              )}
            </button>
          </form>
          <div className="access-note">
            <span>
              <ShieldCheck size={17} />
            </span>
            <p>
              Access is by invitation only.
              <br />
              <strong>
                Your administrator will provide your login details.
              </strong>
            </p>
          </div>
        </motion.div>
        <div className="auth-bottom">
          <span>© {year} Smart Dukaan POS</span>
          <span>
            <LockKeyhole size={12} /> Your workspace. Your control.
          </span>
        </div>
      </section>
      <AnimatePresence>
        {help && (
          <Modal
            title="Let’s get you connected"
            subtitle="A personal workspace for your business."
            close={closeHelp}
          >
            <div className="help-content">
              <span className="empty-icon">
                <CircleHelp size={25} />
              </span>
              <h3>Contact your platform administrator</h3>
              <p>
                Business accounts are created by a Smart Dukaan administrator.
                Ask them for your email and temporary password, or request a
                password reset if you can’t sign in.
              </p>
              <div className="info-box">
                <strong>Setting up your own installation?</strong>
                <p>
                  Start the PostgreSQL and Spring Boot services using the
                  repository’s local development guide. Configure the bootstrap
                  administrator environment variables before the first start.
                </p>
                <code>
                  docker compose --env-file .env -f infrastructure/compose.yml
                  up --build
                </code>
              </div>
              <button className="button primary" onClick={closeHelp}>
                Got it <Check size={16} />
              </button>
            </div>
          </Modal>
        )}
      </AnimatePresence>
    </div>
  );
}
export function ChangePassword({ onDone }: { onDone: () => void }) {
  const [error, setError] = useState(""),
    [busy, setBusy] = useState(false);
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const data = new FormData(e.currentTarget);
    if (data.get("newPassword") !== data.get("confirm")) {
      setError("Your new passwords do not match.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      await api("/auth/password", {
        method: "POST",
        body: JSON.stringify({
          currentPassword: data.get("currentPassword"),
          newPassword: data.get("newPassword"),
        }),
      });
      onDone();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <div className="password-page">
      <Logo />
      <div className="password-card">
        <span className="welcome-icon">
          <LockKeyhole size={26} />
        </span>
        <span className="eyebrow muted">MAKE IT YOURS</span>
        <h1>First, a little security.</h1>
        <p>
          Replace your temporary password with a unique password of at least 16
          characters. All existing sessions will be signed out.
        </p>
        <form onSubmit={submit}>
          <PasswordField
            name="currentPassword"
            label="Temporary / current password"
          />
          <PasswordField
            name="newPassword"
            label="New password"
            minLength={16}
            autoComplete="new-password"
          />
          <PasswordField
            name="confirm"
            label="Confirm new password"
            minLength={16}
            autoComplete="new-password"
          />
          {error && <Alert>{error}</Alert>}
          <button className="button primary" disabled={busy}>
            {busy ? (
              <Spinner />
            ) : (
              <>
                Save password & sign in <ArrowRight size={16} />
              </>
            )}
          </button>
        </form>
      </div>
    </div>
  );
}
