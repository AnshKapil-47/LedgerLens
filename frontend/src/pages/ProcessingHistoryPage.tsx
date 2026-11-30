import { useState } from "react";
import { Link } from "react-router-dom";
import { History } from "lucide-react";
import { DataTable, type ColumnDef } from "../components/common/DataTable";
import { ErrorAlert } from "../components/common/ErrorAlert";
import { PageHeader } from "../components/common/PageHeader";
import { Pager } from "../components/common/Pager";
import { StatusBadge, type BadgeVariant } from "../components/common/StatusBadge";
import { usePagedQuery } from "../hooks/usePagedQuery";
import { listProcessingRuns } from "../services/historyService";
import type { ProcessingRunSummary } from "../types";
import { formatDateTime } from "../utils/format";

const VARIANT: Record<string, BadgeVariant> = { SUCCEEDED: "success", FAILED: "danger", RUNNING: "info", QUEUED: "info", CANCELLED: "neutral" };

const COLUMNS: ColumnDef<ProcessingRunSummary>[] = [
  { key: "runId", header: "Run", render: (r) => `#${r.runId} (attempt ${r.runNumber})` },
  {
    key: "sourceFileName",
    header: "Document",
    render: (r) => (
      <Link to={`/invoices/${r.invoiceId}`} className="font-medium text-slate-900 hover:text-blue-700">
        {r.sourceFileName}
      </Link>
    ),
  },
  { key: "currentStage", header: "Pipeline Stage", render: (r) => r.currentStage ?? "—" },
  {
    key: "status",
    header: "Outcome",
    render: (r) => (
      <div className="flex flex-col items-start gap-0.5">
        <StatusBadge label={r.status} variant={VARIANT[r.status] ?? "neutral"} />
        {r.errorCode && <span className="font-mono text-[10px] text-rose-600">{r.errorCode}</span>}
      </div>
    ),
  },
  { key: "createdAt", header: "Timestamp", render: (r) => formatDateTime(r.createdAt) },
];

export function ProcessingHistoryPage() {
  const [status, setStatus] = useState("");
  const [page, setPage] = useState(0);
  const { data, error, loading, reload } = usePagedQuery(() => listProcessingRuns({ status, page, size: 20 }), [status, page]);

  return (
    <div className="space-y-6">
      <PageHeader title="Processing History" description="Every document processing run, newest first, including failures." />

      <label className="inline-block text-xs font-medium text-slate-600">
        Outcome
        <select value={status} onChange={(e) => { setPage(0); setStatus(e.target.value); }} className="mt-1 block rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
          <option value="">All</option>
          <option value="SUCCEEDED">Succeeded</option>
          <option value="FAILED">Failed</option>
          <option value="RUNNING">Running</option>
          <option value="QUEUED">Queued</option>
        </select>
      </label>

      {error ? (
        <ErrorAlert message={`Could not load processing history: ${error}`} onRetry={reload} />
      ) : loading && !data ? (
        <p className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-500" role="status">Loading processing history…</p>
      ) : (
        <DataTable
          columns={COLUMNS}
          data={data?.items ?? []}
          emptyIcon={History}
          emptyTitle={status ? "No runs with this outcome" : "No processing runs yet"}
          emptyDescription={status ? "Choose a different outcome filter." : "Runs appear here as soon as an invoice is uploaded."}
        />
      )}
      {data && !error && <Pager page={data.page} totalPages={data.totalPages} totalElements={data.totalElements} noun="runs" onPage={setPage} />}
    </div>
  );
}
