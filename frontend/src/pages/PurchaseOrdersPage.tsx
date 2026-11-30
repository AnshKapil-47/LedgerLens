import { useState } from "react";
import { Link, useLocation } from "react-router-dom";
import { ClipboardList, Plus, Search } from "lucide-react";
import { DataTable, type ColumnDef } from "../components/common/DataTable";
import { ErrorAlert } from "../components/common/ErrorAlert";
import { PageHeader } from "../components/common/PageHeader";
import { Pager } from "../components/common/Pager";
import { StatusBadge, type BadgeVariant } from "../components/common/StatusBadge";
import { usePagedQuery } from "../hooks/usePagedQuery";
import { listPurchaseOrders } from "../services/masterDataService";
import type { PurchaseOrderSummary } from "../types";
import { formatDate, formatMoney } from "../utils/format";

const STATUS_VARIANT: Record<string, BadgeVariant> = {
  ISSUED: "success",
  PARTIALLY_INVOICED: "info",
  FULLY_INVOICED: "info",
  DRAFT: "neutral",
  CLOSED: "neutral",
  CANCELLED: "danger",
};

const COLUMNS: ColumnDef<PurchaseOrderSummary>[] = [
  {
    key: "poNumber",
    header: "PO Number",
    render: (po) => (
      <Link to={`/purchase-orders/${po.id}`} className="font-medium text-slate-900 hover:text-blue-700">
        {po.poNumber}
      </Link>
    ),
  },
  { key: "vendorName", header: "Vendor" },
  { key: "poDate", header: "Order Date", render: (po) => formatDate(po.poDate) },
  { key: "itemCount", header: "Lines", align: "right" },
  { key: "totalAmount", header: "Total Amount", align: "right", render: (po) => formatMoney(po.totalAmount) },
  { key: "currencyCode", header: "Currency" },
  { key: "status", header: "Status", render: (po) => <StatusBadge label={po.status} variant={STATUS_VARIANT[po.status] ?? "neutral"} /> },
  {
    key: "actions",
    header: "Actions",
    align: "right",
    render: (po) => (
      <Link to={`/purchase-orders/${po.id}`} className="text-xs font-medium text-blue-600 hover:text-blue-700">
        View details
      </Link>
    ),
  },
];

export function PurchaseOrdersPage() {
  const location = useLocation();
  const notice = (location.state as { notice?: string } | null)?.notice ?? null;
  const [searchInput, setSearchInput] = useState("");
  const [q, setQ] = useState("");
  const [status, setStatus] = useState("");
  const [page, setPage] = useState(0);

  const { data, error, loading, reload } = usePagedQuery(() => listPurchaseOrders({ q, status, page, size: 20 }), [q, status, page]);
  const filtered = q !== "" || status !== "";

  return (
    <div className="space-y-6">
      <PageHeader
        title="Purchase Orders"
        description="Reference purchase orders used for automated invoice matching."
        actions={
          <Link to="/purchase-orders/new" className="inline-flex items-center gap-2 rounded-lg bg-slate-900 px-4 py-2 text-xs font-medium text-white shadow-sm hover:bg-slate-800">
            <Plus className="h-3.5 w-3.5" />
            Create Purchase Order
          </Link>
        }
      />

      {notice && <div role="status" className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-xs text-emerald-700">{notice}</div>}

      <form onSubmit={(e) => { e.preventDefault(); setPage(0); setQ(searchInput.trim()); }} className="flex flex-wrap items-end gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
        <label className="min-w-[14rem] flex-1 text-xs font-medium text-slate-600">
          Search PO number or vendor
          <input value={searchInput} onChange={(e) => setSearchInput(e.target.value)} maxLength={100} className="mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" placeholder="e.g. PO-LL-2026-0081" />
        </label>
        <label className="text-xs font-medium text-slate-600">
          Status
          <select value={status} onChange={(e) => { setPage(0); setStatus(e.target.value); }} className="mt-1 block rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
            <option value="">All</option>
            <option value="ISSUED">Issued</option>
            <option value="DRAFT">Draft</option>
            <option value="PARTIALLY_INVOICED">Partially invoiced</option>
            <option value="FULLY_INVOICED">Fully invoiced</option>
            <option value="CLOSED">Closed</option>
            <option value="CANCELLED">Cancelled</option>
          </select>
        </label>
        <button type="submit" className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-2 text-xs font-medium text-white hover:bg-slate-800">
          <Search className="h-3.5 w-3.5" />
          Search
        </button>
      </form>

      {error ? (
        <ErrorAlert message={`Could not load purchase orders: ${error}`} onRetry={reload} />
      ) : loading && !data ? (
        <p className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-500" role="status">Loading purchase orders…</p>
      ) : (
        <DataTable
          columns={COLUMNS}
          data={data?.items ?? []}
          emptyIcon={ClipboardList}
          emptyTitle={filtered ? "No purchase orders match these filters" : "No purchase orders yet"}
          emptyDescription={
            filtered
              ? "Try a different search or clear the status filter."
              : "Create a purchase order so incoming invoices can be matched against it."
          }
          emptyAction={
            !filtered ? (
              <Link to="/purchase-orders/new" className="inline-flex items-center rounded-lg border border-slate-200 bg-white px-3.5 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50">
                Create Purchase Order
              </Link>
            ) : undefined
          }
        />
      )}
      {data && !error && <Pager page={data.page} totalPages={data.totalPages} totalElements={data.totalElements} noun="purchase orders" onPage={setPage} />}
    </div>
  );
}
