import { lazy, Suspense, useCallback, useEffect, useState } from "react";
import { AnimatePresence, MotionConfig, motion } from "framer-motion";
import { Check, CircleHelp, Wifi, X } from "lucide-react";
import { api, ApiError, setCsrf } from "./api";
import type { User } from "./api";
import type { Notice } from "./types";
import { Logo, Spinner } from "./components/ui";
import { SignIn, ChangePassword } from "./features/auth/Auth";
import { Console } from "./features/platform/Console";
import "./App.css";
import {
  rememberIdentity,
  offlineIdentity,
  forgetIdentity,
} from "./features/retail/offline";
const ShopConsole = lazy(() =>
  import("./features/retail/ShopConsole").then((m) => ({
    default: m.ShopConsole,
  })),
);

export default function App() {
  const [user, setUser] = useState<User | null>(null),
    [starting, setStarting] = useState(true),
    [notice, setNotice] = useState<Notice | null>(null),
    [sessionError, setSessionError] = useState("");
  const notify = useCallback((n: Notice) => setNotice(n), []);
  useEffect(() => {
    let active = true;
    api<User>("/auth/me")
      .then((u) => {
        if (active) {
          setUser(u);
          setCsrf(u.csrfToken);
          void rememberIdentity(u).catch(() => {});
        }
      })
      .catch(async (e) => {
        if (e instanceof ApiError && (e.status === 401 || e.status === 403))
          await forgetIdentity().catch(() => {});
        if (
          active &&
          e instanceof ApiError &&
          (e.status === 0 || e.status >= 500)
        ) {
          const local = await offlineIdentity().catch(() => null);
          if (local) {
            setUser(local);
            return;
          }
        }
        if (active && e instanceof ApiError && e.status !== 401)
          setSessionError(e.message);
      })
      .finally(() => {
        if (active) setStarting(false);
      });
    return () => {
      active = false;
    };
  }, []);
  useEffect(() => {
    if (!notice) return;
    const timer = setTimeout(() => setNotice(null), 6500);
    return () => clearTimeout(timer);
  }, [notice]);
  function login(u: User) {
    if (u.role === "SUPER_ADMIN" || u.mustChangePassword) void forgetIdentity();
    setCsrf(u.csrfToken);
    setUser(u);
    void rememberIdentity(u).catch(() => {});
    setSessionError("");
  }
  async function logout() {
    await api("/auth/logout", { method: "POST" });
    await forgetIdentity();
    setUser(null);
    setCsrf("");
  }
  return (
    <MotionConfig reducedMotion="user" transition={{ duration: 0.2 }}>
      {starting ? (
        <div className="boot">
          <Logo />
          <Spinner />
        </div>
      ) : user ? (
        user.mustChangePassword ? (
          <ChangePassword
            onDone={() => {
              setUser(null);
              setCsrf("");
              notify({
                message: "Password updated. Sign in with your new password.",
              });
            }}
          />
        ) : user.role === "SUPER_ADMIN" ? (
          <Console user={user} logout={logout} notify={notify} />
        ) : (
          <Suspense
            fallback={
              <div className="boot">
                <Spinner />
              </div>
            }
          >
            <ShopConsole user={user} logout={logout} notify={notify} />
          </Suspense>
        )
      ) : (
        <>
          <SignIn onLogin={login} />
          {sessionError && (
            <div className="server-status">
              <Wifi size={15} />
              <span>API not connected. Start the backend to sign in.</span>
              <button
                className="icon-button"
                aria-label="Dismiss connection notice"
                onClick={() => setSessionError("")}
              >
                <X size={15} />
              </button>
            </div>
          )}
        </>
      )}
      <AnimatePresence>
        {notice && (
          <motion.div
            className={`toast ${notice.error ? "toast-error" : ""}`}
            role="status"
            initial={{ opacity: 0, y: 15 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: 10 }}
          >
            {notice.error ? <CircleHelp size={19} /> : <Check size={19} />}
            <span>{notice.message}</span>
            <button
              className="icon-button"
              onClick={() => setNotice(null)}
              aria-label="Dismiss notification"
            >
              <X size={15} />
            </button>
          </motion.div>
        )}
      </AnimatePresence>
    </MotionConfig>
  );
}
