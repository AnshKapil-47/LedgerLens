import { useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { FileText, Search, Upload } from "lucide-react";
import { DataTable, type ColumnDef } from "../components/common/DataTable";
import { ErrorAlert } from "../components/common/ErrorAlert";
import { PageHeader } from "../components/common/PageHeader";
import { Pager } from "../components/common/Pager";
import { StatusBadge, type BadgeVariant } from "../components/common/StatusBadge";
import { usePagedQuery } from "../hooks/usePagedQuery";
import { listInvoices } from "../services/historyService";
import type { InvoiceSummary } from "../types";
import { formatDate, formatDateTime, formatMoney } from "../utils/format";

const PAGE_SIZE = 15;

const PROCESSING_VARIANT: Record<string, BadgeVariant> = {
  COMPLETED: "success",
  FAILED: "danger",
  IN_PROGRESS: "info",
  QUEUED: "info",
  NOT_STARTED: "neutral",
};
const DECISION_VARIANT: Record<string, BadgeVariant> = {
  APPROVED: "success",
  REJECTED: "danger",
  PENDING_REVIEW: "warning",
  PENDING: "neutral",
};

const COLUMNS: ColumnDef<InvoiceSummary>[] = [
  {
    key: "invoiceNumber",
    header: "Invoice Number",
    render: (r) => (
      <Link to={`/invoices/${r.id}`} className="font-medium text-slate-900 hover:text-blue-700">
        {r.invoiceNumber ?? <span className="text-slate-400">(not extracted)</span>}
      </Link>
    ),
  },
  { key: "vendorName", header: "Vendor", render: (r) => r.vendorName ?? "—" },
  { key: "invoiceDate", header: "Invoice Date", render: (r) => formatDate(r.invoiceDate) },
  { key: "totalAmount", header: "Amount", align: "right", render: (r) => formatMoney(r.totalAmount, r.currencyCode) },
  {
    key: "processingStatus",
    header: "Processing",
    render: (r) => (
      <div className="flex flex-col items-start gap-0.5">
        <StatusBadge label={r.processingStatus} variant={PROCESSING_VARIANT[r.processingStatus] ?? "neutral"} />
        {r.failureCode && <span className="font-mono text-[10px] text-rose-600">{r.failureCode}</span>}
      </div>
    ),
  },
  {
    key: "decisionStatus",
    header: "Decision",
    render: (r) => <StatusBadge label={r.decisionStatus} variant={DECISION_VARIANT[r.decisionStatus] ?? "neutral"} />,
  },
  { key: "uploadedAt", header: "Uploaded", render: (r) => formatDateTime(r.uploadedAt) },
  {
    key: "actions",
    header: "Actions",
    align: "right",
    render: (r) => (
      <Link to={`/invoices/${r.id}`} className="text-xs font-medium text-blue-600 hover:text-blue-700">
        View
      </Link>
    ),
  },
];

export function InvoicesPage() {
  const [searchInput, setSearchInput] = useState("");
  const [q, setQ] = useState("");
  const [processingStatus, setProcessingStatus] = useState("");
  const [decisionStatus, setDecisionStatus] = useState("");
  const [direction, setDirection] = useState<"asc" | "desc">("desc");
  const [page, setPage] = useState(0);

  const { data, error, loading, reload } = usePagedQuery(
    () => listInvoices({ q, processingStatus, decisionStatus, direction, page, size: PAGE_SIZE }),
    [q, processingStatus, decisionStatus, direction, page]
  );

  const filtered = q !== "" || processingStatus !== "" || decisionStatus !== "";

  function submit(e: FormEvent) {
    e.preventDefault();
    setPage(0);
    setQ(searchInput.trim());
  }

  return (
    <div className="space-y-6">
      <PageHeader
        title="Invoices"
        description="Invoice history and processing status across all uploaded vendor documents."
        actions={
          <Link
            to="/upload"
            className="inline-flex items-center gap-2 rounded-lg bg-slate-900 px-4 py-2 text-xs font-medium text-white shadow-sm hover:bg-slate-800"
          >
            <Upload className="h-3.5 w-3.5" />
            Upload Invoice
          </Link>
        }
      />

      <form onSubmit={submit} className="flex flex-wrap items-end gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
        <label className="min-w-[14rem] flex-1 text-xs font-medium text-slate-600">
          Search invoice number, vendor or file name
          <input value={searchInput} onChange={(e) => setSearchInput(e.target.value)} maxLength={100} placeholder="e.g. INV-1001 or Northstar" className="mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
        </label>
        <label className="text-xs font-medium text-slate-600">
          Processing
          <select value={processingStatus} onChange={(e) => { setPage(0); setProcessingStatus(e.target.value); }} className="mt-1 block rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
            <option value="">All</option>
            <option value="COMPLETED">Completed</option>
            <option value="FAILED">Failed</option>
            <option value="IN_PROGRESS">In progress</option>
            <option value="QUEUED">Queued</option>
            <option value="NOT_STARTED">Not started</option>
          </select>
        </label>
        <label className="text-xs font-medium text-slate-600">
          Decision
          <select value={decisionStatus} onChange={(e) => { setPage(0); setDecisionStatus(e.target.value); }} className="mt-1 block rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
            <option value="">All</option>
            <option value="APPROVED">Approved</option>
            <option value="PENDING_REVIEW">Pending review</option>
            <option value="REJECTED">Rejected</option>
            <option value="PENDING">Not yet decided</option>
          </select>
        </label>
        <label className="text-xs font-medium text-slate-600">
          Uploaded
          <select value={direction} onChange={(e) => { setPage(0); setDirection(e.target.value as "asc" | "desc"); }} className="mt-1 block rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
            <option value="desc">Newest first</option>
            <option value="asc">Oldest first</option>
          </select>
        </label>
        <button type="submit" className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-2 text-xs font-medium text-white hover:bg-slate-800">
          <Search className="h-3.5 w-3.5" />
          Search
        </button>
        {filtered && (
          <button
            type="button"
            onClick={() => { setSearchInput(""); setQ(""); setProcessingStatus(""); setDecisionStatus(""); setPage(0); }}
            className="rounded-lg border border-slate-200 px-3 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50"
          >
            Clear filters
          </button>
        )}
      </form>

      {error ? (
        <ErrorAlert message={`Could not load invoices: ${error}`} onRetry={reload} />
      ) : loading && !data ? (
        <p className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-500" role="status">
          Loading invoices…
        </p>
      ) : (
        <DataTable
          columns={COLUMNS}
          data={data?.items ?? []}
          emptyIcon={FileText}
          emptyTitle={filtered ? "No invoices match these filters" : "No invoices uploaded yet"}
          emptyDescription={
            filtered
              ? "Try a different search term or clear the filters."
              : "Upload a vendor invoice PDF and it will appear here with its processing status."
          }
          emptyAction={
            filtered ? undefined : (
              <Link to="/upload" className="inline-flex items-center rounded-lg border border-slate-200 bg-white px-3.5 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50">
                Upload Invoice
              </Link>
            )
          }
        />
      )}

      {data && !error && <Pager page={data.page} totalPages={data.totalPages} totalElements={data.totalElements} noun="invoices" onPage={setPage} />}
    </div>
  );
}
