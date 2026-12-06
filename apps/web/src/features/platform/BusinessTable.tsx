import { useState } from "react";
import type { ReactNode } from "react";
import { motion } from "framer-motion";
import {
  ArrowDown,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Pencil,
} from "lucide-react";
import { date } from "../../api";
import type { Business } from "../../api";

export function Pager({
  page,
  total,
  size,
  change,
}: {
  page: number;
  total: number;
  size: number;
  change: (page: number) => void;
}) {
  return (
    <div className="pagination">
      <span>
        {total
          ? `${(page - 1) * size + 1}–${Math.min(page * size, total)} of ${total}`
          : "0 results"}
      </span>
      <div>
        <button
          className="icon-button"
          disabled={page === 1}
          onClick={() => change(page - 1)}
          aria-label="Previous page"
        >
          <ChevronLeft size={17} />
        </button>
        <span>Page {page}</span>
        <button
          className="icon-button"
          disabled={page * size >= total}
          onClick={() => change(page + 1)}
          aria-label="Next page"
        >
          <ChevronRight size={17} />
        </button>
      </div>
    </div>
  );
}
export function Stat({
  label,
  value,
  icon,
  note,
  index,
}: {
  label: string;
  value: number | undefined;
  icon: ReactNode;
  note: string;
  index: number;
}) {
  return (
    <motion.div
      className="stat-card"
      initial={{ opacity: 0, y: 12 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ delay: index * 0.055, duration: 0.25 }}
    >
      <div className="stat-top">
        <span>{label}</span>
        <span className={`stat-icon stat-${index}`}>{icon}</span>
      </div>
      <strong>
        {value === undefined ? (
          <span className="skeleton number-skeleton" />
        ) : (
          <motion.span
            key={value}
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
          >
            {value.toLocaleString()}
          </motion.span>
        )}
      </strong>
      <span className="stat-note">
        <span className={`tiny-dot dot-${index}`} />
        {note}
      </span>
    </motion.div>
  );
}
export function BusinessTable({
  items,
  subscription,
  status,
  edit,
}: {
  items: Business[];
  subscription: (b: Business) => void;
  status: (b: Business) => void;
  edit: (b: Business) => void;
}) {
  const [now] = useState(() => new Date());
  return (
    <div className="table-scroll">
      <table>
        <thead>
          <tr>
            <th>
              Business <ArrowDown size={12} />
            </th>
            <th>Category</th>
            <th>Subscription</th>
            <th>Status</th>
            <th>Expires</th>
            <th>
              <span className="sr-only">Actions</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {items.map((b, i) => (
            <tr key={b.id}>
              <td>
                <div className="business-cell">
                  <span className={`business-avatar avatar-${i % 4}`}>
                    {b.name.slice(0, 2).toUpperCase()}
                  </span>
                  <div>
                    <strong>{b.name}</strong>
                    <small>{b.owner_name}</small>
                  </div>
                </div>
              </td>
              <td>{b.category}</td>
              <td>
                <button className="plan-pill" onClick={() => subscription(b)}>
                  {b.plan_name}
                  <ChevronDown size={12} />
                </button>
              </td>
              <td>
                <button
                  className={`status-pill ${b.status === "ACTIVE" ? "active" : "suspended"}`}
                  onClick={() => status(b)}
                  aria-label={`Change status for ${b.name}`}
                >
                  <span className="tiny-dot" />
                  {b.status === "ACTIVE" ? "Active" : "Suspended"}
                </button>
              </td>
              <td
                className={new Date(b.expires_at) < now ? "expired-text" : ""}
              >
                {date(b.expires_at)}
              </td>
              <td>
                <button
                  className="icon-button"
                  onClick={() => edit(b)}
                  aria-label={`Edit ${b.name}`}
                >
                  <Pencil size={16} />
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
