import { useState } from "react";
import type { FormEvent } from "react";
import { Plus, Trash2 } from "lucide-react";
import { api, money } from "../../api";
import { Alert, Modal, Spinner } from "../../components/ui";
import type { Product, Party, Receipt } from "./model";
export function PurchaseDialog({
  branchId,
  products,
  suppliers,
  close,
  saved,
}: {
  branchId: string;
  products: Product[];
  suppliers: Party[];
  close: () => void;
  saved: () => void;
}) {
  const [lines, setLines] = useState([
      { productId: "", quantity: "1", unitCost: "0" },
    ]),
    [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [key] = useState(() => crypto.randomUUID());
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError("");
    const f = new FormData(e.currentTarget);
    try {
      await api("/purchases", {
        method: "POST",
        headers: { "Idempotency-Key": key },
        body: JSON.stringify({
          branchId,
          supplierId: f.get("supplierId"),
          invoiceNumber: f.get("invoiceNumber"),
          paid: f.get("paid"),
          method: f.get("method"),
          items: lines,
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
    <Modal
      title="Receive a purchase"
      subtitle="Confirmation increases stock and records supplier credit in one transaction."
      close={close}
    >
      <form className="business-form" onSubmit={submit}>
        <label>
          Supplier
          <select name="supplierId" required defaultValue="">
            <option value="" disabled>
              Select supplier
            </option>
            {suppliers.map((s) => (
              <option value={s.id} key={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </label>
        <label>
          Supplier invoice number
          <input name="invoiceNumber" required maxLength={120} />
        </label>
        {lines.map((l, i) => (
          <div className="purchase-line" key={i}>
            <label>
              Product
              <select
                required
                value={l.productId}
                onChange={(e) => {
                  const p = products.find((p) => p.id === e.target.value);
                  setLines(
                    lines.map((v, j) =>
                      i === j
                        ? {
                            ...v,
                            productId: e.target.value,
                            unitCost: String(p?.purchase_price ?? 0),
                          }
                        : v,
                    ),
                  );
                }}
              >
                <option value="" disabled>
                  Select…
                </option>
                {products.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name}
                  </option>
                ))}
              </select>
            </label>
            <div className="form-grid">
              <label>
                Quantity
                <input
                  type="number"
                  min="0.001"
                  step="0.001"
                  value={l.quantity}
                  required
                  onChange={(e) =>
                    setLines(
                      lines.map((v, j) =>
                        i === j ? { ...v, quantity: e.target.value } : v,
                      ),
                    )
                  }
                />
              </label>
              <label>
                Unit cost
                <input
                  type="number"
                  min="0"
                  step="0.0001"
                  value={l.unitCost}
                  required
                  onChange={(e) =>
                    setLines(
                      lines.map((v, j) =>
                        i === j ? { ...v, unitCost: e.target.value } : v,
                      ),
                    )
                  }
                />
              </label>
            </div>
            {lines.length > 1 && (
              <button
                className="text-button"
                type="button"
                onClick={() => setLines(lines.filter((_, j) => j !== i))}
              >
                <Trash2 size={13} /> Remove line
              </button>
            )}
          </div>
        ))}
        <button
          type="button"
          className="text-button"
          disabled={lines.length >= 100}
          onClick={() =>
            setLines([
              ...lines,
              { productId: "", quantity: "1", unitCost: "0" },
            ])
          }
        >
          <Plus size={14} /> Add purchase item
        </button>
        <div className="form-grid">
          <label>
            Amount paid
            <input
              name="paid"
              type="number"
              min="0"
              step="0.01"
              defaultValue="0"
              required
            />
          </label>
          <label>
            Method
            <select name="method">
              {["CASH", "CARD", "BANK", "OTHER"].map((m) => (
                <option key={m}>{m}</option>
              ))}
            </select>
          </label>
        </div>
        <div className="info-box">
          Any unpaid balance is added to the supplier ledger. Costs update
          branch weighted-average inventory valuation.
        </div>
        {error && <Alert>{error}</Alert>}
        <div className="modal-actions">
          <button type="button" className="button secondary" onClick={close}>
            Cancel
          </button>
          <button
            className="button primary"
            disabled={busy || !products.length || !suppliers.length}
          >
            {busy ? <Spinner /> : "Confirm purchase"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
export function ReturnDialog({
  invoice,
  close,
  saved,
}: {
  invoice: Receipt;
  close: () => void;
  saved: () => void;
}) {
  const [quantities, setQuantities] = useState<Record<string, string>>({}),
    [restock, setRestock] = useState<Record<string, boolean>>({}),
    [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [key] = useState(() => crypto.randomUUID());
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    setBusy(true);
    setError("");
    try {
      const items = invoice.items
        .filter((i) => i.id && Number(quantities[i.id] || 0) > 0)
        .map((i) => ({
          saleItemId: i.id,
          quantity: quantities[i.id!],
          restock: restock[i.id!] !== false,
        }));
      if (!items.length)
        throw new Error("Select at least one return quantity.");
      await api("/returns", {
        method: "POST",
        headers: { "Idempotency-Key": key },
        body: JSON.stringify({
          saleId: invoice.id,
          reason: f.get("reason"),
          method: f.get("method"),
          items,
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
    <Modal title="Return items" subtitle={invoice.invoice_number} close={close}>
      <form className="business-form" onSubmit={submit}>
        {invoice.items.map((i) => (
          <div className="return-line" key={i.id}>
            <div>
              <strong>{i.name}</strong>
              <small>
                {Number(i.quantity) - Number(i.returned_quantity || 0)}{" "}
                returnable · {money(Number(i.total))} original line total
              </small>
            </div>
            <label>
              Return quantity
              <input
                type="number"
                min="0"
                step="0.001"
                max={Number(i.quantity) - Number(i.returned_quantity || 0)}
                value={quantities[i.id!] || ""}
                onChange={(e) =>
                  setQuantities({ ...quantities, [i.id!]: e.target.value })
                }
              />
            </label>
            <label className="checkbox-label">
              <input
                type="checkbox"
                checked={restock[i.id!] !== false}
                onChange={(e) =>
                  setRestock({ ...restock, [i.id!]: e.target.checked })
                }
              />{" "}
              Return to sellable stock
            </label>
          </div>
        ))}
        <label>
          Reason
          <input name="reason" required maxLength={240} />
        </label>
        <label>
          Refund method
          <select name="method">
            {["CASH", "CARD", "BANK", "OTHER"].map((m) => (
              <option key={m}>{m}</option>
            ))}
          </select>
        </label>
        <div className="info-box">
          The server calculates the exact reversal. Original unpaid credit is
          reversed first; the remaining refund is recorded using the selected
          method. Non-restocked items retain their original COGS as a loss.
        </div>
        {error && <Alert>{error}</Alert>}
        <div className="modal-actions">
          <button className="button secondary" type="button" onClick={close}>
            Cancel
          </button>
          <button className="button primary" disabled={busy}>
            {busy ? <Spinner /> : "Confirm return"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
