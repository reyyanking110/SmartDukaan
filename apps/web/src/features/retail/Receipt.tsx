import { useState } from "react";
import { Download, Printer } from "lucide-react";
import { Alert, Modal } from "../../components/ui";
import { money, date } from "../../api";
import { escPos, getPrinter } from "./escpos";
import type { Receipt } from "./model";
async function receiptPdf(receipt: Receipt) {
  const { jsPDF } = await import("jspdf");
  const doc = new jsPDF({
    unit: "mm",
    format: [80, Math.max(150, 90 + receipt.items.length * 12)],
  });
  let y = 10;
  const text = (s: string, size = 9) => {
    doc.setFontSize(size);
    const lines = doc.splitTextToSize(s, 66);
    doc.text(lines, 7, y);
    y += lines.length * 4 + 2;
  };
  text(receipt.business_name || "Smart Dukaan", 13);
  text(receipt.invoice_number);
  if (receipt.provisional) text("PROVISIONAL — NOT YET SYNCED");
  text(
    receipt.occurred_at ? new Date(receipt.occurred_at).toLocaleString() : "",
  );
  for (const l of receipt.items)
    text(`${l.name}\n${l.quantity} ${l.unit} x ${l.unit_price} = ${l.total}`);
  text(`Subtotal PKR ${receipt.subtotal}`);
  text(`Discount PKR ${receipt.discount} · Tax PKR ${receipt.tax}`);
  text(`TOTAL PKR ${receipt.total}`, 12);
  text(
    `Paid PKR ${receipt.paid} · Due PKR ${receipt.outstanding ?? (Number(receipt.total) - Number(receipt.paid)).toFixed(2)}`,
  );
  text("Thank you for shopping with us.");
  doc.save(`${receipt.invoice_number}.pdf`);
}
export function ReceiptDialog({
  receipt,
  close,
}: {
  receipt: Receipt;
  close: () => void;
}) {
  const [width, setWidth] = useState("80"),
    [error, setError] = useState(""),
    [printing, setPrinting] = useState(false);
  async function printDirect() {
    setPrinting(true);
    setError("");
    try {
      const printer = getPrinter();
      if (!printer)
        throw new Error(
          "Select a compatible printer in Workspace & hardware first.",
        );
      const text = [
        receipt.business_name || "SMART DUKAAN POS",
        receipt.invoice_number,
        receipt.provisional ? "PROVISIONAL - NOT SYNCHRONIZED" : "",
        ...receipt.items.map(
          (l) => `${l.name}\n${l.quantity} x ${l.unit_price} = ${l.total}`,
        ),
        `Subtotal PKR ${receipt.subtotal}`,
        `Discount PKR ${receipt.discount}`,
        `Tax PKR ${receipt.tax}`,
        `TOTAL PKR ${receipt.total}`,
        `Paid PKR ${receipt.paid}`,
        `Due PKR ${receipt.outstanding ?? Number(receipt.total) - Number(receipt.paid)}`,
        "Thank you for shopping with us.",
      ].join("\n");
      await printer.write(escPos(text, Number(width) as 58 | 80));
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setPrinting(false);
    }
  }
  return (
    <Modal
      title={receipt.provisional ? "Provisional receipt" : "Sale receipt"}
      subtitle={
        receipt.provisional
          ? "Saved on this device. Server validation is still required."
          : "Recorded by the server. The original invoice is immutable."
      }
      close={close}
    >
      <div className="receipt-controls no-print">
        <select
          aria-label="Receipt paper size"
          value={width}
          onChange={(e) => setWidth(e.target.value)}
        >
          <option value="58">58 mm</option>
          <option value="80">80 mm</option>
        </select>
        <button className="button secondary" onClick={() => window.print()}>
          <Printer size={15} /> Print
        </button>
        <button
          className="button secondary"
          onClick={() => void receiptPdf(receipt)}
        >
          <Download size={15} /> PDF
        </button>
      </div>
      <div className="no-print export-actions">
        <button
          className="text-button"
          disabled={!getPrinter() || printing}
          onClick={() => void printDirect()}
        >
          Print to connected ESC/POS printer
        </button>
      </div>
      {error && <Alert>{error}</Alert>}
      <article className={`receipt-paper paper-${width}`}>
        <h3>{receipt.business_name || "Smart Dukaan"}</h3>
        {receipt.contact && <p>{receipt.contact}</p>}
        <p>{receipt.invoice_number}</p>
        {receipt.provisional && <strong>PROVISIONAL · UNSYNCHRONIZED</strong>}
        <p>{receipt.occurred_at ? date(receipt.occurred_at) : ""}</p>
        <p>Cashier: {receipt.cashier || "—"}</p>
        <hr />
        {receipt.items.map((i, n) => (
          <div className="receipt-line" key={i.id || n}>
            <strong>{i.name}</strong>
            <span>
              {i.quantity} {i.unit} × {money(Number(i.unit_price))}
            </span>
            <b>{money(Number(i.total))}</b>
          </div>
        ))}
        <hr />
        <p>
          Subtotal <b>{money(Number(receipt.subtotal))}</b>
        </p>
        <p>
          Discount <b>{money(Number(receipt.discount))}</b>
        </p>
        <p>
          Tax <b>{money(Number(receipt.tax))}</b>
        </p>
        <p className="receipt-total">
          Total <b>{money(Number(receipt.total))}</b>
        </p>
        <p>
          Paid <b>{money(Number(receipt.paid))}</b>
        </p>
        <p>
          Outstanding{" "}
          <b>
            {money(
              Number(
                receipt.outstanding ??
                  Number(receipt.total) - Number(receipt.paid),
              ),
            )}
          </b>
        </p>
        {receipt.payments?.map((p, n) => (
          <p key={n}>
            {p.method} <b>{money(Number(p.amount))}</b>
          </p>
        ))}
        <hr />
        <p>Thank you. See you again!</p>
        <small>SMART BUSINESS. SIMPLE MANAGEMENT.</small>
      </article>
    </Modal>
  );
}
