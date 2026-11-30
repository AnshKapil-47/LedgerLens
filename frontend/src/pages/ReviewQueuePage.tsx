import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { ClipboardCheck, Search } from "lucide-react";
import { Card } from "../components/common/Card";
import { DataTable, type ColumnDef } from "../components/common/DataTable";
import { PageHeader } from "../components/common/PageHeader";
import { StatusBadge, type BadgeVariant } from "../components/common/StatusBadge";
import { fetchReviewQueue } from "../services/reviewService";
import type { DecisionStatus, ReviewQueueItem, ReviewQueuePage as QueuePageData } from "../types";

export const DECISION_VARIANT: Record<DecisionStatus, BadgeVariant> = {
  APPROVED: "success",
  PENDING_REVIEW: "warning",
  REJECTED: "danger",
  PENDING: "neutral",
};

const COLUMNS: ColumnDef<ReviewQueueItem>[] = [
  { key: "invoiceNumber", header: "Invoice Number", render: (r) => r.invoiceNumber ?? "—" },
  { key: "vendorName", header: "Vendor", render: (r) => r.vendorName ?? "—" },
  {
    key: "totalAmount",
    header: "Amount",
    align: "right",
    render: (r) => (r.totalAmount == null ? "—" : `${r.totalAmount.toFixed(2)} ${r.currencyCode ?? ""}`),
  },
  { key: "processingStatus", header: "Processing", render: (r) => <StatusBadge label={r.processingStatus} variant="neutral" /> },
  { key: "decisionStatus", header: "Decision", render: (r) => <StatusBadge label={r.decisionStatus} variant={DECISION_VARIANT[r.decisionStatus]} /> },
  { key: "uploadedAt", header: "Uploaded", render: (r) => new Date(r.uploadedAt).toLocaleString() },
  {
    key: "actions",
    header: "Action",
    align: "right",
    render: (r) => (
      <Link to={`/reviews/${r.invoiceId}`} className="text-xs font-medium text-blue-600 hover:text-blue-800">
        {r.decisionStatus === "PENDING_REVIEW" ? "Review" : "Open"}
      </Link>
    ),
  },
];

export function ReviewQueuePage() {
  const [decision, setDecision] = useState<DecisionStatus | "">("PENDING_REVIEW");
  const [searchInput, setSearchInput] = useState("");
  const [search, setSearch] = useState("");
  const [sort, setSort] = useState<"asc" | "desc">("desc");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<QueuePageData | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setData(await fetchReviewQueue({ decision, search, page, size: 20, sort }));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load the review queue.");
    } finally {
      setLoading(false);
    }
  }, [decision, search, page, sort]);

  useEffect(() => {
    void load();
  }, [load]);

  const onSearch = (e: FormEvent) => {
    e.preventDefault();
    setPage(0);
    setSearch(searchInput);
  };

  return (
    <div className="space-y-6">
      <PageHeader
        title="Review Queue"
        description="Invoices that need a human decision. Open an invoice to correct fields, approve or reject."
      />

      <div className="grid gap-4 sm:grid-cols-3">
        <Card>
          <div className="px-6 py-4">
            <p className="text-xs text-slate-500">Pending review</p>
            <p className="mt-1 text-2xl font-semibold text-slate-900">{data?.pendingReviewCount ?? "—"}</p>
          </div>
        </Card>
      </div>

      <form onSubmit={onSearch} className="flex flex-wrap items-end gap-3">
        <label className="text-xs font-medium text-slate-600">
          Decision
          <select
            value={decision}
            onChange={(e) => {
              setPage(0);
              setDecision(e.target.value as DecisionStatus | "");
            }}
            className="mt-1 block rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm"
          >
            <option value="PENDING_REVIEW">Pending review</option>
            <option value="APPROVED">Approved</option>
            <option value="REJECTED">Rejected</option>
            <option value="PENDING">Not yet validated</option>
            <option value="">All</option>
          </select>
        </label>
        <label className="text-xs font-medium text-slate-600">
          Upload date
          <select value={sort} onChange={(e) => setSort(e.target.value as "asc" | "desc")} className="mt-1 block rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
            <option value="desc">Newest first</option>
            <option value="asc">Oldest first</option>
          </select>
        </label>
        <label className="min-w-[14rem] flex-1 text-xs font-medium text-slate-600">
          Search invoice number or vendor
          <input
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            className="mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            placeholder="e.g. INV-1001 or Acme"
          />
        </label>
        <button type="submit" className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-2 text-xs font-medium text-white hover:bg-slate-800">
          <Search className="h-3.5 w-3.5" />
          Search
        </button>
      </form>

      {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">{error}</div>}

      <DataTable
        columns={COLUMNS}
        data={data?.content ?? []}
        emptyIcon={ClipboardCheck}
        emptyTitle={loading ? "Loading..." : "No invoices match"}
        emptyDescription="Try a different decision filter or search term."
      />

      {data && data.totalPages > 1 && (
        <div className="flex items-center justify-between text-xs text-slate-600">
          <span>
            Page {data.page + 1} of {data.totalPages} · {data.totalElements} invoices
          </span>
          <div className="flex gap-2">
            <button type="button" disabled={page === 0} onClick={() => setPage((p) => p - 1)} className="rounded-lg border border-slate-200 px-3 py-1.5 disabled:opacity-40">
              Previous
            </button>
            <button type="button" disabled={page + 1 >= data.totalPages} onClick={() => setPage((p) => p + 1)} className="rounded-lg border border-slate-200 px-3 py-1.5 disabled:opacity-40">
              Next
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
