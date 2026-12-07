import { motion } from "framer-motion";
import { Download, TrendingUp } from "lucide-react";
import { money, date } from "../../api";
import { Empty } from "../../components/ui";
export type Summary = {
  sales: number;
  cogs: number;
  transactions: number;
  returned: number;
  net_sales: number;
  gross_profit: number;
  expenses: number;
  net_operating_result: number;
  inventory_valuation: number;
  cash_in_hand: number;
  customer_outstanding: number;
  supplier_outstanding: number;
  low_stock: number;
  stock_loss: number;
  purchases: number;
  daily: { day: string; sales: number }[];
  best_sellers: {
    product_id: string;
    name: string;
    quantity: number;
    sales: number;
  }[];
};
import { downloadCsv } from "./export";
async function exportReportPdf(summary: Summary, from: string, to: string) {
  const { jsPDF } = await import("jspdf"),
    doc = new jsPDF();
  doc.setFontSize(20);
  doc.text("Smart Dukaan · Business report", 15, 22);
  doc.setFontSize(11);
  doc.text(`${from} to ${to} · UTC · PKR`, 15, 32);
  let y = 47;
  for (const [key, value] of Object.entries(summary)) {
    if (typeof value === "number") {
      doc.text(
        `${key.replaceAll("_", " ")}: ${Number(value).toLocaleString("en-PK", { maximumFractionDigits: 2 })}`,
        15,
        y,
      );
      y += 9;
    }
  }
  doc.setFontSize(9);
  doc.text(
    "Inventory and tracked cash are current balances; party balances are business-wide.",
    15,
    y + 8,
  );
  doc.save(`business-report-${from}-${to}.pdf`);
}
export function Reports({
  summary,
  from,
  to,
}: {
  summary: Summary;
  from: string;
  to: string;
}) {
  const max = Math.max(1, ...summary.daily.map((d) => Number(d.sales))),
    stats = [
      ["Net sales", summary.net_sales, "After returns, excluding tax"],
      ["Gross profit", summary.gross_profit, "Net sales − net COGS"],
      ["Operating expenses", summary.expenses, "Dated expense records"],
      [
        "Operating result",
        summary.net_operating_result,
        "After expenses & stock loss",
      ],
    ];
  return (
    <>
      <div className="stats-grid retail-stats">
        {stats.map(([label, value, note], i) => (
          <motion.div
            className="stat-card"
            key={label}
            initial={{ opacity: 0, y: 8 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ delay: i * 0.04 }}
          >
            <span className="stat-top">
              {label}
              <TrendingUp size={16} />
            </span>
            <strong>{money(Number(value))}</strong>
            <span className="stat-note">{note}</span>
          </motion.div>
        ))}
      </div>
      <div className="report-grid">
        <section className="panel">
          <div className="panel-heading">
            <div>
              <h3>Sales, day by day</h3>
              <p>Recorded sales before returns · UTC</p>
            </div>
            <span className="label-tag">
              {summary.transactions} transactions
            </span>
          </div>
          {summary.daily.length ? (
            <div
              className="bar-chart"
              role="img"
              aria-label="Daily sales chart"
            >
              {summary.daily.map((d) => (
                <div className="chart-column" key={d.day}>
                  <span>{money(Number(d.sales))}</span>
                  <motion.div
                    initial={{ height: 0 }}
                    animate={{
                      height: `${Math.max(2, (Number(d.sales) / max) * 100)}%`,
                    }}
                    transition={{ duration: 0.4 }}
                    title={`${d.day}: ${money(Number(d.sales))}`}
                  />
                  <small>{date(d.day).slice(0, 6)}</small>
                </div>
              ))}
            </div>
          ) : (
            <Empty title="Your next sale starts the story">
              No recorded sales in this date range.
            </Empty>
          )}
        </section>
        <section className="panel">
          <div className="panel-heading">
            <div>
              <h3>The bigger picture</h3>
              <p>Current balances, not period movements</p>
            </div>
          </div>
          <div className="balance-list">
            {[
              ["Inventory valuation", summary.inventory_valuation],
              ["Tracked cash in hand", summary.cash_in_hand],
              [
                "Customer outstanding · all branches",
                summary.customer_outstanding,
              ],
              [
                "Supplier outstanding · all branches",
                summary.supplier_outstanding,
              ],
              ["Low-stock products", summary.low_stock],
            ].map(([k, v]) => (
              <div key={k}>
                <span>{k}</span>
                <strong>
                  {k === "Low-stock products" ? Number(v) : money(Number(v))}
                </strong>
              </div>
            ))}
          </div>
        </section>
      </div>
      <section className="panel">
        <div className="panel-heading">
          <div>
            <h3>Best sellers</h3>
            <p>
              Original sales quantities and amounts in this period, before
              returns.
            </p>
          </div>
          <div className="export-actions">
            <button
              className="button secondary"
              onClick={() =>
                downloadCsv(
                  `business-report-${from}-${to}.csv`,
                  Object.entries(summary)
                    .filter(([, v]) => typeof v === "number")
                    .map(([metric, value]) => ({ metric, value })),
                )
              }
            >
              <Download size={14} /> CSV
            </button>
            <button
              className="button secondary"
              onClick={() => void exportReportPdf(summary, from, to)}
            >
              PDF report
            </button>
          </div>
        </div>
        {summary.best_sellers.length ? (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Product</th>
                  <th>Quantity</th>
                  <th>Sales</th>
                </tr>
              </thead>
              <tbody>
                {summary.best_sellers.map((p) => (
                  <tr key={p.product_id}>
                    <td>{p.name}</td>
                    <td>{Number(p.quantity)}</td>
                    <td>{money(Number(p.sales))}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <Empty title="Nothing to rank just yet">
            Completed sales will appear in this report.
          </Empty>
        )}
      </section>
    </>
  );
}
