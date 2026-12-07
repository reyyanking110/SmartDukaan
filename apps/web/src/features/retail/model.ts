import Decimal from "decimal.js";
export type Branch = { id: string; name: string };
export type Product = {
  id: string;
  name: string;
  sku: string;
  barcode: string | null;
  unit: string;
  selling_price: number;
  purchase_price?: number;
  tax_rate: number;
  minimum_stock: number;
  quantity: number;
  version: number;
  category_id: string | null;
  brand_id: string | null;
  parent_id: string | null;
  attributes: Record<string, string>;
};
export type Party = {
  id: string;
  name: string;
  phone: string;
  balance: number;
  credit_limit?: number;
};
export type CartLine = { product: Product; quantity: string; discount: string };
export type SaleRequest = {
  branchId: string;
  customerId: string | null;
  deviceId: string;
  occurredAt: string;
  items: {
    productId: string;
    quantity: string;
    discount: string;
    expectedPrice: string;
    expectedTaxRate: string;
  }[];
  payments: { method: string; amount: string }[];
};
export type ReceiptItem = {
  id?: string;
  product_id: string;
  name: string;
  unit: string;
  quantity: number | string;
  unit_price: number | string;
  discount: number | string;
  tax: number | string;
  total: number | string;
  returned_quantity?: number;
};
export type Receipt = {
  id: string;
  invoice_number: string;
  total: number | string;
  paid: number | string;
  outstanding?: number | string;
  subtotal: number | string;
  discount: number | string;
  tax: number | string;
  items: ReceiptItem[];
  business_name?: string;
  contact?: string;
  cashier?: string;
  occurred_at?: string;
  payments?: { method: string; amount: number | string }[];
  returns?: {
    id: string;
    reason: string;
    total: number;
    refund: number;
    created_at: string;
  }[];
  provisional?: boolean;
};
export function lineTotal(line: CartLine) {
  const qty = new Decimal(line.quantity || 0),
    price = new Decimal(line.product.selling_price),
    discount = new Decimal(line.discount || 0);
  const subtotal = qty.times(price).toDecimalPlaces(2, Decimal.ROUND_HALF_UP);
  if (
    qty.lte(0) ||
    qty.decimalPlaces() > 3 ||
    discount.lt(0) ||
    discount.gt(subtotal) ||
    discount.decimalPlaces() > 2
  )
    throw new Error(
      "Use positive quantities (up to 3 decimals) and a discount no greater than the line subtotal.",
    );
  const tax = subtotal
    .minus(discount)
    .times(line.product.tax_rate)
    .div(100)
    .toDecimalPlaces(2, Decimal.ROUND_HALF_UP);
  return { subtotal, discount, tax, total: subtotal.minus(discount).plus(tax) };
}
export function cartTotals(lines: CartLine[]) {
  return lines.reduce(
    (total, line) => {
      const l = lineTotal(line);
      return {
        subtotal: total.subtotal.plus(l.subtotal),
        discount: total.discount.plus(l.discount),
        tax: total.tax.plus(l.tax),
        total: total.total.plus(l.total),
      };
    },
    {
      subtotal: new Decimal(0),
      discount: new Decimal(0),
      tax: new Decimal(0),
      total: new Decimal(0),
    },
  );
}
export function provisionalReceipt(
  id: string,
  request: SaleRequest,
  cart: CartLine[],
  business: string,
  cashier: string,
): Receipt {
  const t = cartTotals(cart),
    paid = request.payments.reduce((s, p) => s.plus(p.amount), new Decimal(0));
  return {
    id,
    invoice_number: `LOCAL-${id}`,
    business_name: business,
    cashier,
    occurred_at: request.occurredAt,
    provisional: true,
    subtotal: t.subtotal.toFixed(2),
    discount: t.discount.toFixed(2),
    tax: t.tax.toFixed(2),
    total: t.total.toFixed(2),
    paid: paid.toFixed(2),
    outstanding: t.total.minus(paid).toFixed(2),
    payments: request.payments,
    items: cart.map((l) => {
      const v = lineTotal(l);
      return {
        product_id: l.product.id,
        name: l.product.name,
        unit: l.product.unit,
        quantity: l.quantity,
        unit_price: l.product.selling_price,
        discount: v.discount.toFixed(2),
        tax: v.tax.toFixed(2),
        total: v.total.toFixed(2),
      };
    }),
  };
}
