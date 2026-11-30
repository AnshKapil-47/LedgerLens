import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { ArrowLeft, ExternalLink, Info, Play } from "lucide-react";
import { Card } from "../components/common/Card";
import { PageHeader } from "../components/common/PageHeader";
import { StatusBadge } from "../components/common/StatusBadge";
import { ApiError } from "../services/apiClient";
import {
  fetchInvoiceDetails,
  fetchInvoiceExtraction,
  fetchInvoiceMatches,
  fetchInvoiceValidation,
  openInvoiceDocument,
  runInvoiceMatching,
  runInvoiceValidation,
} from "../services/invoiceService";
import { ValidationDecisionPanel } from "../components/invoices/ValidationDecisionPanel";
import type {
  InvoiceDetailsResponse,
  InvoiceExtractionResponse,
  MatchingResponse,
  ValidationResponse,
} from "../types";

function PlaceholderNotice({ section }: { section: string }) {
  return (
    <div className="flex items-start gap-2.5 rounded-lg border border-dashed border-slate-200 bg-slate-50 px-4 py-4 text-xs text-slate-600">
      <Info className="mt-0.5 h-4 w-4 shrink-0 text-slate-400" />
      <p>
        <strong>Not yet implemented:</strong> {section} will be populated in future phases.
      </p>
    </div>
  );
}

export function InvoiceDetailsPage() {
  const { invoiceId } = useParams<{ invoiceId: string }>();
  const numericId = invoiceId && /^\d+$/.test(invoiceId) ? Number(invoiceId) : null;
  const [details, setDetails] = useState<InvoiceDetailsResponse | null>(null);
  const [extraction, setExtraction] = useState<InvoiceExtractionResponse | null>(null);
  const [matching, setMatching] = useState<MatchingResponse | null>(null);
  const [matchingBusy, setMatchingBusy] = useState(false);
  const [matchingError, setMatchingError] = useState<string | null>(null);
  const [validation, setValidation] = useState<ValidationResponse | null>(null);
  const [validationBusy, setValidationBusy] = useState(false);
  const [validationError, setValidationError] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!numericId) return;
    let cancelled = false;
    Promise.all([
      fetchInvoiceDetails(numericId),
      fetchInvoiceExtraction(numericId).catch(() => null),
      fetchInvoiceMatches(numericId).catch(() => null),
      fetchInvoiceValidation(numericId).catch(() => null),
    ])
      .then(([inv, ext, matches, validationResult]) => {
        if (cancelled) return;
        setDetails(inv);
        setExtraction(ext);
        setMatching(matches);
        setValidation(validationResult);
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load invoice details");
        }
      });
    return () => {
      cancelled = true;
    };
  }, [numericId]);

  const handleRunMatching = async () => {
    if (!numericId || matchingBusy) return;
    setMatchingBusy(true);
    setMatchingError(null);
    try {
      const result = await runInvoiceMatching(numericId);
      setMatching(result);
    } catch (err) {
      if (err instanceof ApiError) {
        setMatchingError(err.code ? `[${err.code}] ${err.message}` : err.message);
      } else {
        setMatchingError("Failed to execute purchase order matching.");
      }
    } finally {
      setMatchingBusy(false);
    }
  };

  const handleRunValidation = async () => {
    if (!numericId || validationBusy) return;
    setValidationBusy(true);
    setValidationError(null);
    try {
      setValidation(await runInvoiceValidation(numericId));
    } catch (err) {
      if (err instanceof ApiError) {
        setValidationError(err.code ? `[${err.code}] ${err.message}` : err.message);
      } else {
        setValidationError("Failed to execute financial validation.");
      }
    } finally {
      setValidationBusy(false);
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Link
          to="/invoices"
          className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-500 hover:text-slate-900"
        >
          <ArrowLeft className="h-3.5 w-3.5" />
          Back to Invoices
        </Link>
      </div>

      <PageHeader
        title={`Invoice Details${invoiceId ? ` (${invoiceId})` : ""}`}
        description="Structured invoice inspection, purchase order matching, and explainable decision summary."
        actions={
          <div className="flex items-center gap-2">
            {numericId && (
              <>
              <button
                type="button"
                onClick={() => void openInvoiceDocument(numericId).catch(() => setError("Could not open the PDF."))}
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
              >
                <ExternalLink className="h-3.5 w-3.5" />
                View Original PDF
              </button>
              <Link
                to={`/reviews/${numericId}`}
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
              >
                Open review
              </Link>
              </>
            )}
            <StatusBadge
              label={details ? details.processingStatus : "Loading"}
              variant={details?.processingStatus === "COMPLETED" ? "success" : "info"}
            />
          </div>
        }
      />

      {error && (
        <div className="rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-xs text-rose-700">
          {error}
        </div>
      )}

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <Card title="Invoice Information" subtitle="Document metadata & identifiers">
          {details ? (
            <dl className="grid grid-cols-2 gap-3 text-xs">
              <div><dt className="text-slate-500">Invoice Number</dt><dd className="font-medium text-slate-900">{details.invoiceNumber ?? "—"}</dd></div>
              <div><dt className="text-slate-500">Invoice Date</dt><dd className="font-medium text-slate-900">{details.invoiceDate ?? "—"}</dd></div>
              <div><dt className="text-slate-500">Due Date</dt><dd className="font-medium text-slate-900">{details.dueDate ?? "—"}</dd></div>
              <div><dt className="text-slate-500">Total Amount</dt><dd className="font-medium text-slate-900">{details.currencyCode ? `${details.currencyCode} ` : ""}{details.totalAmount ?? "—"}</dd></div>
              <div><dt className="text-slate-500">Source File</dt><dd className="truncate font-medium text-slate-900">{details.sourceFileName}</dd></div>
              <div><dt className="text-slate-500">SHA-256</dt><dd className="truncate font-mono text-slate-700">{details.fileSha256}</dd></div>
            </dl>
          ) : (
            <PlaceholderNotice section="Invoice metadata (number, issue date, due date, currency, totals)" />
          )}
        </Card>

        <Card title="Vendor Information" subtitle="Extracted candidate vendor name">
          {details ? (
            <dl className="space-y-2 text-xs">
              <div><dt className="text-slate-500">Extracted Vendor Name</dt><dd className="font-medium text-slate-900">{details.extractedVendorName ?? "—"}</dd></div>
              <div><dt className="text-slate-500">PO Reference</dt><dd className="font-medium text-slate-900">{details.purchaseOrderReference ?? "—"}</dd></div>
            </dl>
          ) : (
            <PlaceholderNotice section="Vendor identity, tax ID, and payment terms" />
          )}
        </Card>

        <Card title="Extracted Fields" subtitle="OCR & structured AI field extraction">
          {extraction ? (
            <div className="space-y-2 text-xs">
              {extraction.fields.map((f) => (
                <div key={f.fieldName} className="flex items-center justify-between border-b border-slate-100 py-1.5">
                  <span className="font-mono text-slate-600">{f.fieldName}</span>
                  <span className="font-medium text-slate-900">{f.normalizedValue ?? f.rawValue ?? "—"}</span>
                </div>
              ))}
            </div>
          ) : (
            <PlaceholderNotice section="Extracted header fields and line-item table" />
          )}
        </Card>

        <Card
          title="Purchase Order Matching"
          subtitle="Deterministic vendor, PO header, and line-item matching"
          action={
            numericId && (
              <button
                type="button"
                onClick={() => void handleRunMatching()}
                disabled={matchingBusy}
                className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-50"
              >
                <Play className="h-3 w-3" />
                {matchingBusy ? "Matching..." : "Run Matching"}
              </button>
            )
          }
        >
          {!numericId ? (
            <PlaceholderNotice section="Purchase order lookup and line-item matching results" />
          ) : (
            <div className="space-y-4 text-xs">
              {matchingError && (
                <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-rose-700">
                  {matchingError}
                </div>
              )}

              {matching && (
                <>
                  <dl className="grid grid-cols-2 gap-3">
                    <div>
                      <dt className="text-slate-500">Matched Vendor</dt>
                      <dd className="font-medium text-slate-900">
                        {matching.matchedVendor ? matching.matchedVendor.legalName : "Unresolved"} ({matching.vendorIdentificationStatus})
                      </dd>
                    </div>
                    <div>
                      <dt className="text-slate-500">Header Status</dt>
                      <dd>
                        <StatusBadge
                          label={matching.headerMatchingStatus}
                          variant={matching.headerMatchingStatus === "MATCHED" ? "success" : "warning"}
                        />
                      </dd>
                    </div>
                  </dl>

                  {matching.headerExplanation && (
                    <p className="rounded-lg bg-slate-50 px-3 py-2 text-slate-600">
                      {matching.headerExplanation}
                    </p>
                  )}

                  {matching.purchaseOrderMatches.length > 0 && (
                    <div>
                      <h4 className="mb-1.5 font-semibold text-slate-700">Matched Purchase Orders</h4>
                      <div className="space-y-1.5">
                        {matching.purchaseOrderMatches.map((m) => (
                          <div key={m.matchId} className="flex items-center justify-between rounded border border-slate-200 px-3 py-2">
                            <span className="font-mono font-medium text-slate-900">{m.poNumber}</span>
                            <StatusBadge label={m.matchStatus} variant="info" />
                          </div>
                        ))}
                      </div>
                    </div>
                  )}

                  {matching.lineItemMatches.length > 0 && (
                    <div>
                      <h4 className="mb-1.5 font-semibold text-slate-700">Line-Item Matches ({matching.lineItemMatches.length})</h4>
                      <div className="space-y-1.5">
                        {matching.lineItemMatches.map((lm) => (
                          <div key={lm.matchId} className="rounded border border-slate-200 px-3 py-2">
                            <div className="flex items-center justify-between">
                              <span className="font-medium text-slate-900">
                                Inv Line #{lm.invoiceLineNumber} → {lm.poNumber} Line #{lm.poLineNumber}
                              </span>
                              <StatusBadge label={lm.matchingMethod} variant="success" />
                            </div>
                            <p className="mt-1 text-slate-500">
                              Qty: {lm.matchedQuantity} • Amt: {lm.matchedAmount} • {lm.explanation}
                            </p>
                          </div>
                        ))}
                      </div>
                    </div>
                  )}

                  {matching.unmatchedItems.length > 0 && (
                    <div>
                      <h4 className="mb-1.5 font-semibold text-slate-700">Unmatched Items ({matching.unmatchedItems.length})</h4>
                      <div className="space-y-1.5">
                        {matching.unmatchedItems.map((ui) => (
                          <div key={ui.invoiceItemId} className="rounded border border-amber-200 bg-amber-50/50 px-3 py-2 text-amber-900">
                            <span className="font-medium">Line #{ui.lineNumber} ({ui.itemCode ?? ui.description ?? "Unnamed"}):</span>{" "}
                            <span>{ui.reason}</span>
                          </div>
                        ))}
                      </div>
                    </div>
                  )}
                </>
              )}
            </div>
          )}
        </Card>

        <Card
          title="Financial Validation & Decision"
          subtitle="Deterministic duplicate, vendor, PO, calculation and PO-limit checks"
          action={
            numericId && (
              <button
                type="button"
                onClick={() => void handleRunValidation()}
                disabled={validationBusy}
                className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-50"
              >
                <Play className="h-3 w-3" />
                {validationBusy ? "Validating..." : "Run Validation"}
              </button>
            )
          }
        >
          {!numericId ? (
            <PlaceholderNotice section="Financial validation results" />
          ) : (
            <div className="space-y-3">
              {validationError && (
                <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">
                  {validationError}
                </div>
              )}
              {validation ? (
                <ValidationDecisionPanel validation={validation} />
              ) : (
                !validationError && (
                  <p className="text-xs text-slate-500">
                    No validation has been run for this invoice yet. Extraction and purchase order matching must be completed first.
                  </p>
                )
              )}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
