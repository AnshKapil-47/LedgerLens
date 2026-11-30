import { useEffect, useMemo, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { AlertTriangle, ArrowDown, ArrowUp, CheckCircle2, Clock, DollarSign, FileText, RefreshCw, Search, Upload, XCircle } from "lucide-react";
import { Card } from "../components/common/Card";
import { EmptyState } from "../components/common/EmptyState";
import { PageHeader } from "../components/common/PageHeader";
import { StatusBadge } from "../components/common/StatusBadge";
import { CHART_COLORS, DonutChart, HBarList, TrendChart } from "../components/dashboard/Charts";
import { MetricCard } from "../components/dashboard/MetricCard";
import { useDashboardData } from "../hooks/useDashboardData";
import { fetchVendorOptions, type RecentQuery } from "../services/dashboardService";
import type { DashboardFilters, DecisionStatus, VendorOption } from "../types";
import { DECISION_VARIANT } from "./ReviewQueuePage";

const NO_FILTERS: DashboardFilters = { from: "", to: "", vendorId: "", decisionStatus: "" };
const DEFAULT_RECENT: RecentQuery = { search: "", sort: "desc", page: 0, size: 10 };

function money(amount: number, currency: string): string {
  try {
    return new Intl.NumberFormat(undefined, { style: "currency", currency }).format(amount);
  } catch {
    return `${amount.toFixed(2)} ${currency}`; // e.g. the UNKNOWN bucket
  }
}

function pct(v: number | null): string {
  return v === null || v === undefined ? "—" : `${v.toFixed(1)}%`;
}

function duration(seconds: number | null): string {
  if (seconds === null || seconds === undefined) return "—";
  if (seconds < 90) return `${seconds.toFixed(1)} s`;
  return `${(seconds / 60).toFixed(1)} min`;
}

export function DashboardPage() {
  const [filters, setFilters] = useState<DashboardFilters>(NO_FILTERS);
  const [recent, setRecent] = useState<RecentQuery>(DEFAULT_RECENT);
  const [searchInput, setSearchInput] = useState("");
  const [vendors, setVendors] = useState<VendorOption[]>([]);

  const rangeInvalid = Boolean(filters.from && filters.to && filters.from > filters.to);
  const { data, loading, error, updatedAt, reload } = useDashboardData(filters, recent, !rangeInvalid);

  useEffect(() => {
    fetchVendorOptions().then(setVendors).catch(() => setVendors([]));
  }, []);

  const change = (patch: Partial<DashboardFilters>) => {
    setFilters((f) => ({ ...f, ...patch }));
    setRecent((r) => ({ ...r, page: 0 }));
  };
  const reset = () => {
    setFilters(NO_FILTERS);
    setRecent(DEFAULT_RECENT);
    setSearchInput("");
  };
  const filtersActive = JSON.stringify(filters) !== JSON.stringify(NO_FILTERS) || recent.search !== "";

  const s = data.summary;
  const applied = s?.filters;
  const processing = data.processing;
  const exceptions = data.exceptions;
  const rec = data.recent;

  const decisionSlices = useMemo(
    () =>
      data.decisions
        ? [
            { label: "Approved", value: data.decisions.approved, color: CHART_COLORS.approved },
            { label: "Pending review", value: data.decisions.pendingReview, color: CHART_COLORS.pendingReview },
            { label: "Rejected", value: data.decisions.rejected, color: CHART_COLORS.rejected },
            { label: "Not yet decided", value: data.decisions.notYetDecided, color: CHART_COLORS.neutral },
          ]
        : [],
    [data.decisions]
  );

  const onSearch = (e: FormEvent) => {
    e.preventDefault();
    setRecent((r) => ({ ...r, search: searchInput, page: 0 }));
  };

  const hint = (n: number | undefined, text: string) => (n === undefined ? "Loading…" : text);

  return (
    <div className="space-y-6">
      <PageHeader
        title="Dashboard"
        description="Operational overview of invoice intake, decisions, processing and exceptions."
        actions={
          <Link to="/upload" className="inline-flex items-center gap-2 rounded-lg bg-slate-900 px-4 py-2 text-xs font-medium text-white shadow-sm hover:bg-slate-800">
            <Upload className="h-3.5 w-3.5" />
            Upload Invoice
          </Link>
        }
      />

      {/* ---- filters ---- */}
      <div className="flex flex-wrap items-end gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
        <label className="text-xs font-medium text-slate-600">
          From
          <input type="date" value={filters.from} max={filters.to || undefined} onChange={(e) => change({ from: e.target.value })} className="mt-1 block rounded-lg border border-slate-300 px-3 py-1.5 text-sm" />
        </label>
        <label className="text-xs font-medium text-slate-600">
          To
          <input type="date" value={filters.to} min={filters.from || undefined} onChange={(e) => change({ to: e.target.value })} className="mt-1 block rounded-lg border border-slate-300 px-3 py-1.5 text-sm" />
        </label>
        <label className="text-xs font-medium text-slate-600">
          Vendor
          <select value={filters.vendorId} onChange={(e) => change({ vendorId: e.target.value })} className="mt-1 block max-w-[14rem] rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm">
            <option value="">All vendors</option>
            {vendors.map((v) => (
              <option key={v.id} value={v.id}>{v.name}</option>
            ))}
          </select>
        </label>
        <label className="text-xs font-medium text-slate-600">
          Decision
          <select value={filters.decisionStatus} onChange={(e) => change({ decisionStatus: e.target.value as DecisionStatus | "" })} className="mt-1 block rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm">
            <option value="">All decisions</option>
            <option value="APPROVED">Approved</option>
            <option value="PENDING_REVIEW">Pending review</option>
            <option value="REJECTED">Rejected</option>
            <option value="PENDING">Not yet decided</option>
          </select>
        </label>
        <button type="button" onClick={reset} disabled={!filtersActive} className="rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-40">
          Reset filters
        </button>
        <div className="ml-auto flex items-center gap-2 text-[11px] text-slate-500">
          {applied && (
            <span>
              {applied.from} → {applied.to} ({applied.timezone}){!filters.from && !filters.to ? " · default range" : ""}
            </span>
          )}
          {updatedAt && <span>· updated {updatedAt.toLocaleTimeString()}</span>}
          <button type="button" onClick={reload} aria-label="Refresh dashboard" className="rounded-lg border border-slate-200 p-1.5 text-slate-500 hover:bg-slate-50">
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
          </button>
        </div>
      </div>

      {rangeInvalid && <div role="alert" className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-800">The start date must not be after the end date.</div>}
      {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">{error}{s ? " Showing the last data that loaded." : ""}</div>}

      {/* ---- KPI cards ---- */}
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-5">
        <MetricCard label="Total Invoices" value={s ? String(s.totalInvoices) : "…"} hint={hint(s?.totalInvoices, s && s.notYetDecided > 0 ? `${s.notYetDecided} not yet decided` : "Distinct invoices in range")} icon={FileText} tone="info" />
        <MetricCard label="Approved" value={s ? String(s.approved) : "…"} hint={hint(s?.approved, `Approval rate ${pct(data.decisions?.approvalPercentage ?? null)}`)} icon={CheckCircle2} tone="success" />
        <MetricCard label="Pending Review" value={s ? String(s.pendingReview) : "…"} hint="Awaiting a human decision" icon={Clock} tone="warning" />
        <MetricCard label="Rejected" value={s ? String(s.rejected) : "…"} hint="Automatically or manually rejected" icon={XCircle} tone="danger" />
        <MetricCard label="Processing Failures" value={s ? String(s.processingFailures) : "…"} hint="Invoices whose processing failed" icon={AlertTriangle} tone={s && s.processingFailures > 0 ? "danger" : "neutral"} />
      </div>

      <Card title="Invoice value by currency" subtitle="Each currency is totalled separately; currencies are never added together">
        {!s ? (
          <p className="text-xs text-slate-500">Loading…</p>
        ) : s.valueByCurrency.length === 0 ? (
          <EmptyState icon={DollarSign} title="No invoice amounts" description="No invoice with an extracted total amount matches the selected filters." />
        ) : (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {s.valueByCurrency.map((c) => (
              <div key={c.currency} className="rounded-lg border border-slate-200 p-3">
                <p className="text-xs font-medium text-slate-500">{c.currency === "UNKNOWN" ? "Currency not extracted" : c.currency}</p>
                <p className="mt-1 text-lg font-semibold text-slate-900">{c.currency === "UNKNOWN" ? c.totalAmount.toFixed(2) : money(c.totalAmount, c.currency)}</p>
                <p className="mt-0.5 text-[11px] text-slate-500">
                  {c.invoiceCount} invoice{c.invoiceCount === 1 ? "" : "s"} · approved {c.currency === "UNKNOWN" ? c.approvedAmount.toFixed(2) : money(c.approvedAmount, c.currency)}
                </p>
              </div>
            ))}
          </div>
        )}
        {s && s.invoicesWithoutAmount > 0 && <p className="mt-3 text-[11px] text-slate-500">{s.invoicesWithoutAmount} invoice(s) without an extracted total are not included in these amounts.</p>}
      </Card>

      {/* ---- charts ---- */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
        <Card title="Invoice volume over time" subtitle="Uploads per day, and their current decision" className="lg:col-span-2">
          {!data.trends ? <p className="text-xs text-slate-500">Loading…</p> : data.trends.totalUploaded === 0 ? (
            <EmptyState icon={FileText} title="No invoices in this period" description="Try a wider date range or reset the filters." />
          ) : (
            <TrendChart points={data.trends.points} />
          )}
        </Card>
        <Card title="Decision status" subtitle={data.decisions ? `Approval rate ${pct(data.decisions.approvalPercentage)} of decided invoices` : undefined}>
          {!data.decisions ? <p className="text-xs text-slate-500">Loading…</p> : data.decisions.totalInvoices === 0 ? (
            <EmptyState icon={CheckCircle2} title="No decisions yet" description="Nothing matches the selected filters." />
          ) : (
            <DonutChart slices={decisionSlices} centerLabel="invoices" />
          )}
        </Card>
      </div>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <Card title="Processing outcomes" subtitle="Processing runs of the invoices above (runs, not invoices)">
          {!processing ? <p className="text-xs text-slate-500">Loading…</p> : processing.totalRuns === 0 ? (
            <EmptyState icon={Clock} title="No processing runs" description="No processing run belongs to the selected invoices." />
          ) : (
            <div className="space-y-4">
              <HBarList
                items={[
                  { label: "Succeeded", value: processing.succeeded, color: CHART_COLORS.approved },
                  { label: "Failed", value: processing.failed, color: CHART_COLORS.rejected },
                  { label: "Queued", value: processing.queued, color: CHART_COLORS.neutral },
                  { label: "Running", value: processing.running, color: CHART_COLORS.uploaded },
                  { label: "Cancelled", value: processing.cancelled, color: "#cbd5e1" },
                ]}
              />
              <dl className="grid grid-cols-3 gap-3 text-xs">
                <div><dt className="text-slate-500">Success rate</dt><dd className="font-semibold text-slate-900">{pct(processing.successRatePercent)}</dd></div>
                <div><dt className="text-slate-500">Failure rate</dt><dd className="font-semibold text-slate-900">{pct(processing.failureRatePercent)}</dd></div>
                <div><dt className="text-slate-500">Avg. duration</dt><dd className="font-semibold text-slate-900">{duration(processing.averageDurationSeconds)}</dd></div>
              </dl>
              <p className="text-[11px] text-slate-400">{processing.totalRuns} runs over {processing.invoicesWithRuns} invoices · duration from {processing.runsWithDuration} finished runs with valid timestamps</p>
            </div>
          )}
        </Card>

        <Card title="Validation exceptions" subtitle="Latest validation evaluation of each invoice only">
          {!exceptions ? <p className="text-xs text-slate-500">Loading…</p> : exceptions.evaluatedInvoices === 0 ? (
            <EmptyState icon={AlertTriangle} title="No validated invoices" description="Exceptions appear once invoices have been validated." />
          ) : (
            <div className="space-y-4">
              <dl className="grid grid-cols-2 gap-3 text-xs sm:grid-cols-4">
                <div><dt className="text-slate-500">Invoices affected</dt><dd className="font-semibold text-slate-900">{exceptions.affectedInvoices} / {exceptions.evaluatedInvoices}</dd></div>
                <div><dt className="text-slate-500">Failed checks</dt><dd className="font-semibold text-rose-700">{exceptions.failedChecks}</dd></div>
                <div><dt className="text-slate-500">Warnings</dt><dd className="font-semibold text-amber-700">{exceptions.warningChecks}</dd></div>
                <div><dt className="text-slate-500">Missing data</dt><dd className="font-semibold text-slate-900">{exceptions.missingDataChecks}</dd></div>
              </dl>
              {exceptions.topCodes.length === 0 ? (
                <p className="text-xs text-emerald-700">No current exceptions in the evaluated invoices.</p>
              ) : (
                <>
                  <HBarList items={exceptions.topCodes.map((c) => ({ label: c.code, value: c.failed + c.warnings + c.missingData, color: c.failed > 0 ? CHART_COLORS.rejected : CHART_COLORS.pendingReview, title: c.explanation }))} />
                  <ul className="space-y-1 text-[11px] text-slate-500">
                    {exceptions.topCodes.slice(0, 5).map((c) => (
                      <li key={c.code}><strong className="text-slate-700">{c.code}</strong> ({c.invoicesAffected} invoice{c.invoicesAffected === 1 ? "" : "s"}): {c.explanation}</li>
                    ))}
                  </ul>
                </>
              )}
            </div>
          )}
        </Card>
      </div>

      <Card title="Recent processing failures" subtitle="Failed processing runs for the selected invoices">
        {!exceptions ? <p className="text-xs text-slate-500">Loading…</p> : exceptions.recentFailures.length === 0 ? (
          <p className="text-xs text-slate-500">No failed processing runs.</p>
        ) : (
          <ul className="divide-y divide-slate-100 text-xs">
            {exceptions.recentFailures.map((f) => (
              <li key={f.runId} className="flex flex-wrap items-center gap-x-3 gap-y-1 py-2">
                <Link to={`/invoices/${f.invoiceId}`} className="font-medium text-blue-600 hover:text-blue-800">{f.invoiceNumber ?? f.sourceFileName}</Link>
                <StatusBadge label={f.errorCode ?? "UNKNOWN"} variant="danger" />
                <span className="text-slate-600">{f.explanation}</span>
                <span className="ml-auto text-slate-400">run {f.runNumber} · {new Date(f.occurredAt).toLocaleString()}</span>
              </li>
            ))}
          </ul>
        )}
      </Card>

      {/* ---- recent invoices ---- */}
      <Card
        title="Recent invoice activity"
        subtitle="Latest uploaded invoices (uses the filters above)"
        action={<Link to="/reviews" className="text-xs font-medium text-blue-600 hover:text-blue-700">Open review queue</Link>}
      >
        <form onSubmit={onSearch} className="mb-3 flex flex-wrap items-center gap-2">
          <input value={searchInput} onChange={(e) => setSearchInput(e.target.value)} placeholder="Search invoice number or vendor" maxLength={100} className="min-w-[14rem] flex-1 rounded-lg border border-slate-300 px-3 py-1.5 text-sm" />
          <button type="submit" className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800">
            <Search className="h-3.5 w-3.5" /> Search
          </button>
        </form>
        {!rec ? <p className="text-xs text-slate-500">Loading…</p> : rec.content.length === 0 ? (
          <EmptyState icon={FileText} title="No invoices found" description={recent.search ? "No invoice matches that search in the selected period." : "No invoice was uploaded in the selected period."} />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="min-w-full text-xs">
                <thead>
                  <tr className="text-left text-slate-500">
                    <th className="py-2 pr-4 font-medium">Invoice number</th>
                    <th className="py-2 pr-4 font-medium">Vendor</th>
                    <th className="py-2 pr-4 text-right font-medium">Amount</th>
                    <th className="py-2 pr-4 font-medium">Currency</th>
                    <th className="py-2 pr-4 font-medium">Processing</th>
                    <th className="py-2 pr-4 font-medium">Decision</th>
                    <th className="py-2 pr-4 font-medium">
                      <button type="button" onClick={() => setRecent((r) => ({ ...r, sort: r.sort === "desc" ? "asc" : "desc", page: 0 }))} className="inline-flex items-center gap-1 font-medium hover:text-slate-900" aria-label="Toggle sort by upload date">
                        Uploaded {rec.sort === "desc" ? <ArrowDown className="h-3 w-3" /> : <ArrowUp className="h-3 w-3" />}
                      </button>
                    </th>
                    <th className="py-2 text-right font-medium">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {rec.content.map((r) => (
                    <tr key={r.invoiceId}>
                      <td className="py-2 pr-4 font-medium text-slate-900">{r.invoiceNumber ?? "—"}</td>
                      <td className="py-2 pr-4">{r.vendorName ?? "—"}</td>
                      <td className="py-2 pr-4 text-right tabular-nums">{r.totalAmount === null ? "—" : r.totalAmount.toFixed(2)}</td>
                      <td className="py-2 pr-4">{r.currencyCode ?? "—"}</td>
                      <td className="py-2 pr-4"><StatusBadge label={r.processingStatus} variant={r.processingStatus === "FAILED" ? "danger" : "neutral"} /></td>
                      <td className="py-2 pr-4"><StatusBadge label={r.decisionStatus} variant={DECISION_VARIANT[r.decisionStatus]} /></td>
                      <td className="py-2 pr-4 whitespace-nowrap">{new Date(r.uploadedAt).toLocaleString()}</td>
                      <td className="py-2 text-right whitespace-nowrap">
                        <Link to={`/invoices/${r.invoiceId}`} className="font-medium text-blue-600 hover:text-blue-800">Details</Link>
                        {" · "}
                        <Link to={`/reviews/${r.invoiceId}`} className="font-medium text-blue-600 hover:text-blue-800">{r.decisionStatus === "PENDING_REVIEW" ? "Review" : "Open review"}</Link>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="mt-3 flex items-center justify-between text-xs text-slate-600">
              <span>{rec.totalElements} invoice{rec.totalElements === 1 ? "" : "s"} · page {rec.page + 1} of {Math.max(rec.totalPages, 1)}</span>
              <div className="flex gap-2">
                <button type="button" disabled={recent.page === 0} onClick={() => setRecent((r) => ({ ...r, page: r.page - 1 }))} className="rounded-lg border border-slate-200 px-3 py-1.5 disabled:opacity-40">Previous</button>
                <button type="button" disabled={recent.page + 1 >= rec.totalPages} onClick={() => setRecent((r) => ({ ...r, page: r.page + 1 }))} className="rounded-lg border border-slate-200 px-3 py-1.5 disabled:opacity-40">Next</button>
              </div>
            </div>
          </>
        )}
      </Card>
    </div>
  );
}
