import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { ArrowLeft } from "lucide-react";
import { Card } from "../components/common/Card";
import { ErrorAlert } from "../components/common/ErrorAlert";
import { PageHeader } from "../components/common/PageHeader";
import { StatusBadge } from "../components/common/StatusBadge";
import { ApiError } from "../services/apiClient";
import { fetchPurchaseOrder } from "../services/masterDataService";
import type { PurchaseOrderDetail } from "../types";
import { formatDate, formatMoney } from "../utils/format";

export function PurchaseOrderDetailsPage() {
  const { poId } = useParams<{ poId: string }>();
  const id = poId && /^\d+$/.test(poId) ? Number(poId) : null;
  const [po, setPo] = useState<PurchaseOrderDetail | null>(null);
  const [error, setError] = useState<string | null>(id === null ? "Invalid purchase order id." : null);

  useEffect(() => {
    if (id === null) return;
    let cancelled = false;
    fetchPurchaseOrder(id)
      .then((result) => !cancelled && setPo(result))
      .catch((e: unknown) => !cancelled && setError(e instanceof ApiError ? e.message : "Could not load the purchase order."));
    return () => {
      cancelled = true;
    };
  }, [id]);

  return (
    <div className="space-y-6">
      <Link to="/purchase-orders" className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-600 hover:text-slate-900">
        <ArrowLeft className="h-3.5 w-3.5" />
        Back to purchase orders
      </Link>
      <PageHeader
        title={po ? `Purchase Order ${po.poNumber}` : "Purchase Order"}
        description={po ? `${po.vendorName} · ordered ${formatDate(po.poDate)}` : "Purchase order details and line items."}
        actions={po ? <StatusBadge label={po.status} variant={po.status === "ISSUED" ? "success" : "neutral"} /> : undefined}
      />
      {error && <ErrorAlert message={error} />}
      {!po && !error && <p className="text-sm text-slate-500" role="status">Loading…</p>}
      {po && (
        <>
          <Card title="Summary">
            <dl className="grid grid-cols-2 gap-3 text-xs sm:grid-cols-4">
              <div><dt className="text-slate-500">Vendor</dt><dd className="font-medium text-slate-900">{po.vendorName}</dd></div>
              <div><dt className="text-slate-500">Currency</dt><dd className="font-medium text-slate-900">{po.currencyCode}</dd></div>
              <div><dt className="text-slate-500">Expected delivery</dt><dd className="font-medium text-slate-900">{formatDate(po.expectedDeliveryDate)}</dd></div>
              <div><dt className="text-slate-500">Notes</dt><dd className="font-medium text-slate-900">{po.notes ?? "—"}</dd></div>
              <div><dt className="text-slate-500">Subtotal</dt><dd className="font-medium text-slate-900">{formatMoney(po.subtotalAmount, po.currencyCode)}</dd></div>
              <div><dt className="text-slate-500">Tax</dt><dd className="font-medium text-slate-900">{formatMoney(po.taxAmount, po.currencyCode)}</dd></div>
              <div><dt className="text-slate-500">Shipping / discount</dt><dd className="font-medium text-slate-900">{formatMoney(po.shippingAmount)} / {formatMoney(po.discountAmount)}</dd></div>
              <div><dt className="text-slate-500">Total</dt><dd className="text-sm font-semibold text-slate-900">{formatMoney(po.totalAmount, po.currencyCode)}</dd></div>
            </dl>
          </Card>
          <Card title="Line items">
            <div className="overflow-x-auto">
              <table className="min-w-full divide-y divide-slate-200 text-sm">
                <thead className="bg-slate-50 text-xs uppercase tracking-wider text-slate-500">
                  <tr>
                    <th className="px-4 py-2 text-left">#</th>
                    <th className="px-4 py-2 text-left">Description</th>
                    <th className="px-4 py-2 text-left">SKU</th>
                    <th className="px-4 py-2 text-right">Qty</th>
                    <th className="px-4 py-2 text-right">Unit price</th>
                    <th className="px-4 py-2 text-right">Tax %</th>
                    <th className="px-4 py-2 text-right">Line total</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {po.items.map((i) => (
                    <tr key={i.id}>
                      <td className="px-4 py-2">{i.lineNumber}</td>
                      <td className="px-4 py-2">{i.description}</td>
                      <td className="px-4 py-2 font-mono text-xs">{i.itemCode ?? "—"}</td>
                      <td className="px-4 py-2 text-right">{i.quantity}</td>
                      <td className="px-4 py-2 text-right">{formatMoney(i.unitPrice)}</td>
                      <td className="px-4 py-2 text-right">{i.taxRate}</td>
                      <td className="px-4 py-2 text-right font-medium">{formatMoney(i.lineTotal)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Card>
        </>
      )}
    </div>
  );
}
