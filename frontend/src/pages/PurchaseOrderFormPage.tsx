import { useEffect, useMemo, useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { ArrowLeft, Plus, Trash2 } from "lucide-react";
import { Card } from "../components/common/Card";
import { ErrorAlert } from "../components/common/ErrorAlert";
import { PageHeader } from "../components/common/PageHeader";
import { ApiError } from "../services/apiClient";
import { createPurchaseOrder, listVendors } from "../services/masterDataService";
import type { Vendor } from "../types";
import { formatMoney } from "../utils/format";

interface LineForm {
  description: string;
  itemCode: string;
  quantity: string;
  unitPrice: string;
  taxRate: string;
}

const EMPTY_LINE: LineForm = { description: "", itemCode: "", quantity: "1", unitPrice: "", taxRate: "" };

const round4 = (n: number) => Math.round(n * 10000) / 10000;
const num = (s: string) => (s.trim() === "" ? NaN : Number(s));

function lineAmounts(line: LineForm) {
  const qty = num(line.quantity);
  const price = num(line.unitPrice);
  const rate = line.taxRate.trim() === "" ? 0 : num(line.taxRate);
  const subtotal = Number.isFinite(qty) && Number.isFinite(price) ? round4(qty * price) : 0;
  const tax = Number.isFinite(rate) ? round4((subtotal * rate) / 100) : 0;
  return { subtotal, tax, total: round4(subtotal + tax) };
}

export function PurchaseOrderFormPage() {
  const navigate = useNavigate();
  const [vendors, setVendors] = useState<Vendor[]>([]);
  const [vendorsError, setVendorsError] = useState<string | null>(null);
  const [vendorId, setVendorId] = useState("");
  const [poNumber, setPoNumber] = useState("");
  const [poDate, setPoDate] = useState(new Date().toISOString().slice(0, 10));
  const [deliveryDate, setDeliveryDate] = useState("");
  const [currency, setCurrency] = useState("USD");
  const [status, setStatus] = useState<"ISSUED" | "DRAFT">("ISSUED");
  const [shipping, setShipping] = useState("");
  const [discount, setDiscount] = useState("");
  const [expectedTotal, setExpectedTotal] = useState("");
  const [notes, setNotes] = useState("");
  const [lines, setLines] = useState<LineForm[]>([{ ...EMPTY_LINE }, { ...EMPTY_LINE }]);
  const [errors, setErrors] = useState<string[]>([]);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    listVendors({ size: 100 })
      .then((page) => setVendors(page.items.filter((v) => v.status !== "BLOCKED")))
      .catch((e: unknown) => setVendorsError(e instanceof ApiError ? e.message : "Could not load vendors."));
  }, []);

  const totals = useMemo(() => {
    const sums = lines.reduce(
      (acc, l) => {
        const a = lineAmounts(l);
        return { subtotal: acc.subtotal + a.subtotal, tax: acc.tax + a.tax };
      },
      { subtotal: 0, tax: 0 }
    );
    const ship = shipping.trim() === "" ? 0 : num(shipping);
    const disc = discount.trim() === "" ? 0 : num(discount);
    const total = round4(sums.subtotal + sums.tax + (Number.isFinite(ship) ? ship : 0) - (Number.isFinite(disc) ? disc : 0));
    return { subtotal: round4(sums.subtotal), tax: round4(sums.tax), total };
  }, [lines, shipping, discount]);

  function updateLine(index: number, patch: Partial<LineForm>) {
    setLines((ls) => ls.map((l, i) => (i === index ? { ...l, ...patch } : l)));
  }

  function validate(): string[] {
    const problems: string[] = [];
    if (vendorId === "") problems.push("Select a vendor.");
    if (poNumber.trim() === "") problems.push("PO number is required.");
    if (poDate === "") problems.push("Order date is required.");
    if (!/^[A-Za-z]{3}$/.test(currency)) problems.push("Currency must be a 3-letter code such as USD.");
    if (deliveryDate !== "" && poDate !== "" && deliveryDate < poDate) problems.push("Expected delivery date cannot be before the order date.");
    if (lines.length === 0) problems.push("Add at least one line item.");
    lines.forEach((l, i) => {
      const n = i + 1;
      if (l.description.trim() === "") problems.push(`Line ${n}: description is required.`);
      const qty = num(l.quantity);
      if (!(qty > 0)) problems.push(`Line ${n}: quantity must be greater than 0.`);
      const price = num(l.unitPrice);
      if (!(price >= 0)) problems.push(`Line ${n}: unit price is required and cannot be negative.`);
      if (l.taxRate.trim() !== "" && !(num(l.taxRate) >= 0 && num(l.taxRate) <= 100)) problems.push(`Line ${n}: tax rate must be between 0 and 100.`);
    });
    if (shipping.trim() !== "" && !(num(shipping) >= 0)) problems.push("Shipping cannot be negative.");
    if (discount.trim() !== "" && !(num(discount) >= 0)) problems.push("Discount cannot be negative.");
    if (totals.total < 0) problems.push("Discount cannot exceed the order total.");
    if (expectedTotal.trim() !== "") {
      const expected = num(expectedTotal);
      if (!(expected >= 0)) problems.push("Expected total cannot be negative.");
      else if (Math.abs(expected - totals.total) > 0.01) problems.push(`Expected total ${formatMoney(expected)} does not match the calculated total ${formatMoney(totals.total)}.`);
    }
    return problems;
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    const problems = validate();
    setErrors(problems);
    if (problems.length > 0) return;
    setSaving(true);
    try {
      const created = await createPurchaseOrder({
        vendorId: Number(vendorId),
        poNumber: poNumber.trim(),
        poDate,
        expectedDeliveryDate: deliveryDate || undefined,
        currencyCode: currency.toUpperCase(),
        status,
        shippingAmount: shipping.trim() === "" ? undefined : num(shipping),
        discountAmount: discount.trim() === "" ? undefined : num(discount),
        expectedTotal: expectedTotal.trim() === "" ? undefined : num(expectedTotal),
        notes: notes.trim() || undefined,
        items: lines.map((l) => ({
          description: l.description.trim(),
          itemCode: l.itemCode.trim() || undefined,
          quantity: num(l.quantity),
          unitPrice: num(l.unitPrice),
          taxRate: l.taxRate.trim() === "" ? undefined : num(l.taxRate),
        })),
      });
      navigate("/purchase-orders", { state: { notice: `Purchase order ${created.poNumber} created for ${created.vendorName}.` } });
    } catch (err) {
      setErrors([err instanceof ApiError ? err.message : "Could not create the purchase order."]);
    } finally {
      setSaving(false);
    }
  }

  const input = "mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-sm";
  const cell = "w-full rounded-md border border-slate-300 px-2 py-1.5 text-sm";

  return (
    <div className="space-y-6">
      <Link to="/purchase-orders" className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-600 hover:text-slate-900">
        <ArrowLeft className="h-3.5 w-3.5" />
        Back to purchase orders
      </Link>
      <PageHeader title="Create Purchase Order" description="Structured purchase order entry. It is stored in the database and used by invoice matching immediately." />

      <form onSubmit={submit} noValidate className="space-y-6">
        {errors.length > 0 && (
          <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-xs text-rose-700">
            <p className="font-semibold">Please fix the following:</p>
            <ul className="mt-1 list-disc pl-5">
              {errors.map((m) => (
                <li key={m}>{m}</li>
              ))}
            </ul>
          </div>
        )}
        {vendorsError && <ErrorAlert message={`Could not load vendors: ${vendorsError}`} />}

        <Card title="Order details">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
            <label className="text-xs font-medium text-slate-600 sm:col-span-2">
              Vendor *
              <select value={vendorId} onChange={(e) => setVendorId(e.target.value)} className={input}>
                <option value="">Select a vendor…</option>
                {vendors.map((v) => (
                  <option key={v.id} value={v.id}>
                    {v.legalName}
                    {v.status !== "ACTIVE" ? ` (${v.status})` : ""}
                  </option>
                ))}
              </select>
              {vendors.length === 0 && !vendorsError && (
                <span className="mt-1 block text-slate-500">
                  No vendors yet. <Link to="/vendors" className="font-medium text-blue-600">Create a vendor first</Link>.
                </span>
              )}
            </label>
            <label className="text-xs font-medium text-slate-600">
              PO number *
              <input value={poNumber} onChange={(e) => setPoNumber(e.target.value)} maxLength={64} className={input} placeholder="PO-LL-2026-0081" />
            </label>
            <label className="text-xs font-medium text-slate-600">
              Order date *
              <input type="date" value={poDate} onChange={(e) => setPoDate(e.target.value)} className={input} />
            </label>
            <label className="text-xs font-medium text-slate-600">
              Expected delivery
              <input type="date" value={deliveryDate} onChange={(e) => setDeliveryDate(e.target.value)} className={input} />
            </label>
            <label className="text-xs font-medium text-slate-600">
              Currency *
              <input value={currency} onChange={(e) => setCurrency(e.target.value.toUpperCase())} maxLength={3} className={input} />
            </label>
            <label className="text-xs font-medium text-slate-600">
              Status
              <select value={status} onChange={(e) => setStatus(e.target.value as "ISSUED" | "DRAFT")} className={input}>
                <option value="ISSUED">Issued (can be matched to invoices)</option>
                <option value="DRAFT">Draft</option>
              </select>
            </label>
            <label className="text-xs font-medium text-slate-600">
              Shipping
              <input type="number" min="0" step="0.01" value={shipping} onChange={(e) => setShipping(e.target.value)} className={input} />
            </label>
            <label className="text-xs font-medium text-slate-600">
              Discount
              <input type="number" min="0" step="0.01" value={discount} onChange={(e) => setDiscount(e.target.value)} className={input} />
            </label>
            <label className="text-xs font-medium text-slate-600">
              Expected total (optional check)
              <input type="number" min="0" step="0.01" value={expectedTotal} onChange={(e) => setExpectedTotal(e.target.value)} className={input} />
            </label>
            <label className="text-xs font-medium text-slate-600 sm:col-span-2 lg:col-span-3">
              Notes
              <input value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={2000} className={input} />
            </label>
          </div>
        </Card>

        <Card
          title="Line items"
          action={
            <button type="button" onClick={() => setLines((ls) => [...ls, { ...EMPTY_LINE }])} className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50">
              <Plus className="h-3.5 w-3.5" />
              Add line
            </button>
          }
        >
          <div className="overflow-x-auto">
            <table className="min-w-full text-sm">
              <thead className="text-xs uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-2 py-2 text-left">Description *</th>
                  <th className="px-2 py-2 text-left">SKU</th>
                  <th className="px-2 py-2 text-right">Qty *</th>
                  <th className="px-2 py-2 text-right">Unit price *</th>
                  <th className="px-2 py-2 text-right">Tax %</th>
                  <th className="px-2 py-2 text-right">Line total</th>
                  <th className="px-2 py-2" />
                </tr>
              </thead>
              <tbody>
                {lines.map((line, i) => (
                  <tr key={i} className="align-top">
                    <td className="px-2 py-1.5"><input aria-label={`Line ${i + 1} description`} value={line.description} onChange={(e) => updateLine(i, { description: e.target.value })} maxLength={500} className={`${cell} min-w-[14rem]`} /></td>
                    <td className="px-2 py-1.5"><input aria-label={`Line ${i + 1} SKU`} value={line.itemCode} onChange={(e) => updateLine(i, { itemCode: e.target.value })} maxLength={64} className={`${cell} w-28`} /></td>
                    <td className="px-2 py-1.5"><input aria-label={`Line ${i + 1} quantity`} type="number" min="0" step="any" value={line.quantity} onChange={(e) => updateLine(i, { quantity: e.target.value })} className={`${cell} w-24 text-right`} /></td>
                    <td className="px-2 py-1.5"><input aria-label={`Line ${i + 1} unit price`} type="number" min="0" step="0.01" value={line.unitPrice} onChange={(e) => updateLine(i, { unitPrice: e.target.value })} className={`${cell} w-28 text-right`} /></td>
                    <td className="px-2 py-1.5"><input aria-label={`Line ${i + 1} tax rate`} type="number" min="0" max="100" step="any" value={line.taxRate} onChange={(e) => updateLine(i, { taxRate: e.target.value })} className={`${cell} w-20 text-right`} /></td>
                    <td className="px-2 py-1.5 text-right font-medium text-slate-900">{formatMoney(lineAmounts(line).total)}</td>
                    <td className="px-2 py-1.5 text-right">
                      <button type="button" aria-label={`Remove line ${i + 1}`} disabled={lines.length === 1} onClick={() => setLines((ls) => ls.filter((_, idx) => idx !== i))} className="rounded-md p-1.5 text-slate-500 hover:bg-slate-100 hover:text-rose-600 disabled:opacity-30">
                        <Trash2 className="h-4 w-4" />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <dl className="mt-4 ml-auto grid max-w-xs grid-cols-2 gap-1 text-xs">
            <dt className="text-slate-500">Subtotal</dt><dd className="text-right font-medium">{formatMoney(totals.subtotal)}</dd>
            <dt className="text-slate-500">Tax</dt><dd className="text-right font-medium">{formatMoney(totals.tax)}</dd>
            <dt className="text-slate-900 font-semibold">Total ({currency || "—"})</dt><dd className="text-right text-sm font-semibold text-slate-900">{formatMoney(totals.total)}</dd>
          </dl>
        </Card>

        <div className="flex gap-2">
          <button type="submit" disabled={saving} className="rounded-lg bg-slate-900 px-5 py-2.5 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-50">
            {saving ? "Saving…" : "Create purchase order"}
          </button>
          <Link to="/purchase-orders" className="rounded-lg border border-slate-200 px-5 py-2.5 text-xs font-medium text-slate-700 hover:bg-slate-50">
            Cancel
          </Link>
        </div>
      </form>
    </div>
  );
}
