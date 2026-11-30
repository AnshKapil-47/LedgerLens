import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Link, useParams } from "react-router-dom";
import { ArrowLeft, Pencil, Play, RefreshCw } from "lucide-react";
import { Card } from "../components/common/Card";
import { PageHeader } from "../components/common/PageHeader";
import { StatusBadge } from "../components/common/StatusBadge";
import { ValidationDecisionPanel } from "../components/invoices/ValidationDecisionPanel";
import { ApiError, apiGetBlob } from "../services/apiClient";
import { runInvoiceMatching, runInvoiceValidation } from "../services/invoiceService";
import { approveInvoice, correctField, fetchReview, overrideDecision, rejectInvoice } from "../services/reviewService";
import type { InvoiceDetailsResponse, ReviewDetailResponse } from "../types";
import { DECISION_VARIANT } from "./ReviewQueuePage";

type FieldType = "text" | "date" | "number";

interface HeaderFieldDef {
  name: string;
  label: string;
  extractionKey: string;
  type: FieldType;
  current: (inv: InvoiceDetailsResponse, d: ReviewDetailResponse) => string;
}

const text = (v: unknown) => (v === null || v === undefined || v === "" ? "—" : String(v));

const HEADER_FIELDS: HeaderFieldDef[] = [
  { name: "vendorId", label: "Vendor (ID)", extractionKey: "vendor_name", type: "number", current: (_i, d) => (d.vendor ? `${d.vendor.id} · ${d.vendor.legalName}` : "unresolved") },
  { name: "invoiceNumber", label: "Invoice number", extractionKey: "invoice_number", type: "text", current: (i) => text(i.invoiceNumber) },
  { name: "invoiceDate", label: "Invoice date", extractionKey: "invoice_date", type: "date", current: (i) => text(i.invoiceDate) },
  { name: "dueDate", label: "Due date", extractionKey: "due_date", type: "date", current: (i) => text(i.dueDate) },
  { name: "currencyCode", label: "Currency", extractionKey: "currency_code", type: "text", current: (i) => text(i.currencyCode) },
  { name: "purchaseOrderReference", label: "PO reference", extractionKey: "purchase_order_reference", type: "text", current: (i) => text(i.purchaseOrderReference) },
  { name: "subtotalAmount", label: "Subtotal", extractionKey: "subtotal_amount", type: "number", current: (i) => text(i.subtotalAmount) },
  { name: "taxAmount", label: "Tax", extractionKey: "tax_amount", type: "number", current: (i) => text(i.taxAmount) },
  { name: "shippingAmount", label: "Shipping", extractionKey: "shipping_amount", type: "number", current: (i) => text(i.shippingAmount) },
  { name: "discountAmount", label: "Discount", extractionKey: "discount_amount", type: "number", current: (i) => text(i.discountAmount) },
  { name: "totalAmount", label: "Total", extractionKey: "total_amount", type: "number", current: (i) => text(i.totalAmount) },
];

const LINE_FIELDS: { name: string; label: string; type: FieldType }[] = [
  { name: "description", label: "Description", type: "text" },
  { name: "itemCode", label: "Item code", type: "text" },
  { name: "quantity", label: "Quantity", type: "number" },
  { name: "unitPrice", label: "Unit price", type: "number" },
  { name: "taxRate", label: "Tax rate (%)", type: "number" },
  { name: "taxAmount", label: "Tax amount", type: "number" },
  { name: "lineSubtotal", label: "Line subtotal", type: "number" },
  { name: "lineTotal", label: "Line total", type: "number" },
];

interface EditTarget {
  fieldName: string;
  label: string;
  type: FieldType;
  invoiceItemId?: number;
  lineLabel?: string;
}

function errorText(err: unknown, fallback: string): string {
  if (err instanceof ApiError) return err.code ? `[${err.code}] ${err.message}` : err.message;
  return err instanceof Error ? err.message : fallback;
}

export function ReviewPage() {
  const { invoiceId } = useParams<{ invoiceId: string }>();
  const id = invoiceId && /^\d+$/.test(invoiceId) ? Number(invoiceId) : null;

  const [data, setData] = useState<ReviewDetailResponse | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [pdfUrl, setPdfUrl] = useState<string | null>(null);
  const [pdfError, setPdfError] = useState<string | null>(null);

  const [edit, setEdit] = useState<EditTarget | null>(null);
  const [editValue, setEditValue] = useState("");
  const [editReason, setEditReason] = useState("");

  const [comment, setComment] = useState("");
  const [rejectReason, setRejectReason] = useState("");
  const [overrideTarget, setOverrideTarget] = useState<"APPROVED" | "REJECTED">("APPROVED");
  const [overrideReason, setOverrideReason] = useState("");

  const load = useCallback(async () => {
    if (!id) return;
    try {
      setData(await fetchReview(id));
      setError(null);
    } catch (err) {
      setError(errorText(err, "Failed to load the review."));
    }
  }, [id]);

  useEffect(() => {
    void load();
  }, [load]);

  // The PDF endpoint needs the bearer token, so fetch it as a blob and show it from an object URL.
  const documentUrl = data?.documentUrl;
  useEffect(() => {
    if (!documentUrl) return;
    let objectUrl: string | null = null;
    let cancelled = false;
    apiGetBlob(documentUrl)
      .then((blob) => {
        if (cancelled) return;
        objectUrl = URL.createObjectURL(blob);
        setPdfUrl(objectUrl);
      })
      .catch((err) => !cancelled && setPdfError(errorText(err, "Could not load the PDF.")));
    return () => {
      cancelled = true;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [documentUrl]);

  const act = async (fn: () => Promise<unknown>, success: string) => {
    if (busy) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await fn();
      setNotice(success);
      await load();
    } catch (err) {
      setError(errorText(err, "The action failed."));
    } finally {
      setBusy(false);
    }
  };

  const startEdit = (target: EditTarget, current: string) => {
    setEdit(target);
    setEditValue(current === "—" ? "" : current);
    setEditReason("");
  };

  const submitCorrection = async (e: FormEvent) => {
    e.preventDefault();
    if (!id || !edit) return;
    await act(async () => {
      await correctField(id, {
        fieldName: edit.fieldName,
        invoiceItemId: edit.invoiceItemId ?? null,
        correctedValue: editValue.trim(),
        reason: editReason.trim(),
      });
      setEdit(null);
    }, "Correction saved. Re-run validation before approving.");
  };

  if (!id) return <p className="text-sm text-rose-700">Invalid invoice id.</p>;
  if (!data) {
    return error ? (
      <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">{error}</div>
    ) : (
      <p className="text-sm text-slate-500">Loading review...</p>
    );
  }

  const inv = data.invoice;
  const decision = data.currentDecision;
  const pending = decision === "PENDING_REVIEW";
  const extractedByName = new Map((data.originalExtraction?.fields ?? []).map((f) => [f.fieldName, f]));
  const canOverride = decision !== "PENDING";

  return (
    <div className="space-y-6">
      <Link to="/reviews" className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-500 hover:text-slate-900">
        <ArrowLeft className="h-3.5 w-3.5" />
        Back to review queue
      </Link>

      <PageHeader
        title={`Review invoice ${inv.invoiceNumber ?? `#${inv.id}`}`}
        description={`${inv.sourceFileName} · uploaded ${new Date(inv.createdAt).toLocaleString()}`}
        actions={
          <div className="flex items-center gap-2">
            <StatusBadge label={decision} variant={DECISION_VARIANT[decision]} />
            {data.automatedDecision && data.automatedDecision !== decision && (
              <span className="text-xs text-slate-500">automated: {data.automatedDecision}</span>
            )}
            <button type="button" onClick={() => void load()} className="rounded-lg border border-slate-200 p-1.5 text-slate-500 hover:bg-slate-50" aria-label="Reload">
              <RefreshCw className="h-3.5 w-3.5" />
            </button>
          </div>
        }
      />

      {error && <div role="alert" className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">{error}</div>}
      {notice && <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-xs text-emerald-700">{notice}</div>}
      {data.requiresRevalidation && (
        <div className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-800">
          Fields were corrected after the last validation. Run matching (if the vendor or PO changed) and validation again before approving.
        </div>
      )}

      <div className="grid grid-cols-[minmax(0,1fr)] gap-6 xl:grid-cols-2">
        <Card title="Original document" subtitle="Fetched with your session; not publicly accessible">
          {pdfUrl ? (
            <iframe title="Invoice PDF" src={pdfUrl} className="h-[34rem] w-full rounded-lg border border-slate-200" />
          ) : (
            <p className="text-xs text-slate-500">{pdfError ?? "Loading PDF..."}</p>
          )}
        </Card>

        <Card
          title="Invoice fields"
          subtitle="Current value vs. the original AI extraction (which is never overwritten)"
          action={
            pending && (
              <div className="flex gap-2">
                <button type="button" disabled={busy} onClick={() => void act(() => runInvoiceMatching(id), "Matching re-run.")} className="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50">
                  <Play className="h-3 w-3" /> Run matching
                </button>
                <button type="button" disabled={busy} onClick={() => void act(() => runInvoiceValidation(id), "Validation re-run.")} className="inline-flex items-center gap-1 rounded-lg bg-slate-900 px-2.5 py-1.5 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-50">
                  <Play className="h-3 w-3" /> Run validation
                </button>
              </div>
            )
          }
        >
          <div className="overflow-x-auto">
            <table className="min-w-full text-xs">
              <thead>
                <tr className="text-left text-slate-500">
                  <th className="py-1.5 pr-3 font-medium">Field</th>
                  <th className="py-1.5 pr-3 font-medium">Current</th>
                  <th className="py-1.5 pr-3 font-medium">AI original</th>
                  <th className="py-1.5 pr-3 font-medium">Confidence / evidence</th>
                  <th />
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {HEADER_FIELDS.map((f) => {
                  const ai = extractedByName.get(f.extractionKey);
                  const current = f.current(inv, data);
                  return (
                    <tr key={f.name} className="align-top">
                      <td className="py-2 pr-3 font-medium text-slate-700">{f.label}</td>
                      <td className="py-2 pr-3 text-slate-900">{current}</td>
                      <td className="py-2 pr-3 text-slate-500">{ai ? text(ai.normalizedValue ?? ai.rawValue) : "—"}</td>
                      <td className="py-2 pr-3 text-slate-500">
                        {ai ? (
                          <>
                            <StatusBadge label={ai.fieldStatus} variant={ai.fieldStatus === "EXTRACTED" ? "success" : "warning"} />{" "}
                            {ai.confidenceScore != null && <span>{Math.round(Number(ai.confidenceScore) * 100)}%</span>}
                            {ai.evidenceQuote && <p className="mt-0.5 italic text-slate-400">“{ai.evidenceQuote}” (p.{ai.sourcePage ?? "?"}{ai.evidenceVerified ? ", verified" : ""})</p>}
                          </>
                        ) : "—"}
                      </td>
                      <td className="py-2 text-right">
                        {pending && (
                          <button type="button" onClick={() => startEdit({ fieldName: f.name, label: f.label, type: f.type }, f.name === "vendorId" ? (data.vendor ? String(data.vendor.id) : "") : current)} className="text-blue-600 hover:text-blue-800" aria-label={`Edit ${f.label}`}>
                            <Pencil className="h-3.5 w-3.5" />
                          </button>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          {data.originalExtraction && (
            <p className="mt-3 text-[11px] text-slate-400">
              Extraction {data.originalExtraction.extractionStatus}
              {data.originalExtraction.overallConfidence != null && ` · overall confidence ${Math.round(Number(data.originalExtraction.overallConfidence) * 100)}%`}
            </p>
          )}
        </Card>
      </div>

      {edit && (
        <Card title={`Correct ${edit.lineLabel ? `${edit.lineLabel} · ` : ""}${edit.label}`} subtitle="A reason is mandatory; original and corrected values are both kept">
          <form onSubmit={(e) => void submitCorrection(e)} className="grid gap-3 sm:grid-cols-[1fr_2fr_auto] sm:items-end">
            <label className="text-xs font-medium text-slate-600">
              Corrected value
              <input
                type={edit.type === "date" ? "date" : "text"}
                inputMode={edit.type === "number" ? "decimal" : undefined}
                required
                value={editValue}
                onChange={(e) => setEditValue(e.target.value)}
                className="mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
              />
            </label>
            <label className="text-xs font-medium text-slate-600">
              Reason
              <input required value={editReason} onChange={(e) => setEditReason(e.target.value)} className="mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" placeholder="Why is this being changed?" />
            </label>
            <div className="flex gap-2">
              <button type="submit" disabled={busy || !editValue.trim() || !editReason.trim()} className="rounded-lg bg-slate-900 px-3 py-2 text-xs font-medium text-white disabled:opacity-50">
                Save correction
              </button>
              <button type="button" onClick={() => setEdit(null)} className="rounded-lg border border-slate-200 px-3 py-2 text-xs text-slate-600">
                Cancel
              </button>
            </div>
          </form>
        </Card>
      )}

      <Card title={`Line items (${inv.items.length})`} subtitle="Current values; use the pencil to correct a line field">
        {inv.items.length === 0 ? (
          <p className="text-xs text-slate-500">No line items were extracted.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="min-w-full text-xs">
              <thead>
                <tr className="text-left text-slate-500">
                  {["#", "Code", "Description", "Qty", "Unit price", "Tax %", "Tax", "Subtotal", "Total", ""].map((h) => (
                    <th key={h} className="py-1.5 pr-3 font-medium">{h}</th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {inv.items.map((it) => (
                  <tr key={it.id}>
                    <td className="py-2 pr-3">{it.lineNumber}</td>
                    <td className="py-2 pr-3">{text(it.itemCode)}</td>
                    <td className="py-2 pr-3">{text(it.description)}</td>
                    <td className="py-2 pr-3">{text(it.quantity)}</td>
                    <td className="py-2 pr-3">{text(it.unitPrice)}</td>
                    <td className="py-2 pr-3">{text(it.taxRate)}</td>
                    <td className="py-2 pr-3">{text(it.taxAmount)}</td>
                    <td className="py-2 pr-3">{text(it.lineSubtotal)}</td>
                    <td className="py-2 pr-3">{text(it.lineTotal)}</td>
                    <td className="py-2 text-right">
                      {pending && (
                        <select
                          aria-label={`Correct a field of line ${it.lineNumber}`}
                          value=""
                          onChange={(e) => {
                            const f = LINE_FIELDS.find((x) => x.name === e.target.value);
                            if (!f) return;
                            const cur = (it as unknown as Record<string, unknown>)[f.name];
                            startEdit({ fieldName: f.name, label: f.label, type: f.type, invoiceItemId: it.id, lineLabel: `Line ${it.lineNumber}` }, text(cur));
                          }}
                          className="rounded border border-slate-200 px-1 py-0.5 text-xs"
                        >
                          <option value="">Edit…</option>
                          {LINE_FIELDS.map((f) => (
                            <option key={f.name} value={f.name}>{f.label}</option>
                          ))}
                        </select>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <div className="grid grid-cols-[minmax(0,1fr)] gap-6 xl:grid-cols-2">
        <Card title="Purchase order matching" subtitle="Phase 4 deterministic matches (read-only here)">
          <div className="space-y-2 text-xs">
            <p>
              Vendor: <strong>{data.vendor?.legalName ?? "unresolved"}</strong> ({data.matching.vendorIdentificationStatus}) · Header: <StatusBadge label={data.matching.headerMatchingStatus} variant={data.matching.headerMatchingStatus === "MATCHED" ? "success" : "warning"} />
            </p>
            {data.matching.headerExplanation && <p className="text-slate-600">{data.matching.headerExplanation}</p>}
            {data.matching.purchaseOrderMatches.map((m) => (
              <p key={m.matchId} className="rounded border border-slate-200 px-2 py-1.5">{m.poNumber} · {m.matchStatus} · {m.explanation}</p>
            ))}
            {data.matching.unmatchedItems.length > 0 && (
              <p className="text-amber-700">{data.matching.unmatchedItems.length} line(s) without a PO line match.</p>
            )}
          </div>
        </Card>

        <Card title="Financial validation" subtitle="Latest automated evaluation">
          {data.validation ? (
            <ValidationDecisionPanel validation={data.validation} />
          ) : (
            <p className="text-xs text-slate-500">Validation has not been run yet.</p>
          )}
        </Card>
      </div>

      <Card title="Review decision" subtitle="Actions are recorded as Public Demo Visitor">
        <div className="space-y-6 text-xs">
          {!pending && <p className="text-slate-600">Approve and reject are available only while the invoice is PENDING_REVIEW (currently {decision}).</p>}
          <div className="grid gap-4 lg:grid-cols-2">
            <div className="space-y-2">
              <label className="block font-medium text-slate-700">
                Approval comment (optional)
                <input value={comment} onChange={(e) => setComment(e.target.value)} className="mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
              </label>
              <button
                type="button"
                disabled={!pending || busy || data.requiresRevalidation}
                onClick={() => void act(() => approveInvoice(id, comment), "Invoice approved.")}
                className="rounded-lg bg-emerald-600 px-4 py-2 text-sm font-medium text-white hover:bg-emerald-700 disabled:opacity-50"
              >
                Approve
              </button>
              {pending && data.requiresRevalidation && <p className="text-amber-700">Re-run validation to enable approval.</p>}
            </div>
            <div className="space-y-2">
              <label className="block font-medium text-slate-700">
                Rejection reason (required)
                <input value={rejectReason} onChange={(e) => setRejectReason(e.target.value)} className="mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
              </label>
              <button
                type="button"
                disabled={!pending || busy || !rejectReason.trim()}
                onClick={() => void act(() => rejectInvoice(id, rejectReason.trim()), "Invoice rejected.")}
                className="rounded-lg bg-rose-600 px-4 py-2 text-sm font-medium text-white hover:bg-rose-700 disabled:opacity-50"
              >
                Reject
              </button>
            </div>
          </div>

          <div className="space-y-2 border-t border-slate-100 pt-4">
            <p className="font-semibold text-slate-700">Decision override</p>
            <div className="grid gap-3 sm:grid-cols-[10rem_1fr_auto] sm:items-end">
              <select value={overrideTarget} onChange={(e) => setOverrideTarget(e.target.value as "APPROVED" | "REJECTED")} className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
                <option value="APPROVED">Override to APPROVED</option>
                <option value="REJECTED">Override to REJECTED</option>
              </select>
              <input value={overrideReason} onChange={(e) => setOverrideReason(e.target.value)} placeholder="Mandatory reason" className="rounded-lg border border-slate-300 px-3 py-2 text-sm" />
              <button
                type="button"
                disabled={!canOverride || busy || !overrideReason.trim() || overrideTarget === decision}
                onClick={() => void act(() => overrideDecision(id, overrideTarget, overrideReason.trim()), "Decision overridden.")}
                className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white disabled:opacity-50"
              >
                Override
              </button>
            </div>
          </div>
        </div>
      </Card>

      <Card title="Corrections" subtitle="Every reviewer correction, original vs corrected">
        {data.corrections.length === 0 ? (
          <p className="text-xs text-slate-500">No corrections have been made.</p>
        ) : (
          <ul className="space-y-2 text-xs">
            {data.corrections.map((c) => (
              <li key={c.id} className="rounded border border-slate-200 px-3 py-2">
                <strong>{c.fieldName}</strong>
                {c.invoiceItemId != null && ` (line item ${c.invoiceItemId})`}: <span className="text-slate-500 line-through">{text(c.originalValue)}</span> → <span className="font-medium">{text(c.correctedValue)}</span>
                <span className="block text-slate-500">Reason: {c.reason} · {new Date(c.correctedAt).toLocaleString()}</span>
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card title="Review history" subtitle="Append-only trail of review actions">
        {data.history.length === 0 ? (
          <p className="text-xs text-slate-500">No review actions yet.</p>
        ) : (
          <ul className="space-y-2 text-xs">
            {data.history.map((h) => (
              <li key={h.id} className="rounded border border-slate-200 px-3 py-2">
                <div className="flex flex-wrap items-center gap-2">
                  <StatusBadge label={h.actionType} variant="info" />
                  <span className="font-medium text-slate-800">{h.reviewerName}</span>
                  {h.reviewerUsername && <span className="text-slate-400">@{h.reviewerUsername}</span>}
                  <span className="text-slate-400">{new Date(h.createdAt).toLocaleString()}</span>
                </div>
                {(h.previousDecision || h.newDecision) && (
                  <p className="mt-1 text-slate-600">
                    {text(h.previousDecision)} → {text(h.newDecision)}
                    {h.automatedDecision && ` (automated decision: ${h.automatedDecision})`}
                  </p>
                )}
                {h.comment && <p className="mt-1 text-slate-700">{h.comment}</p>}
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  );
}
