import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import {
  AlertCircle,
  CheckCircle2,
  Cpu,
  ExternalLink,
  FileCheck2,
  Loader2,
} from "lucide-react";
import { Card } from "../components/common/Card";
import { EmptyState } from "../components/common/EmptyState";
import { PageHeader } from "../components/common/PageHeader";
import { StatusBadge } from "../components/common/StatusBadge";
import { UploadDropzone } from "../components/invoices/UploadDropzone";
import {
  fetchInvoiceDetails,
  fetchInvoiceExtraction,
  fetchProcessingRunStatus,
  openInvoiceDocument,
} from "../services/invoiceService";
import type {
  InvoiceDetailsResponse,
  InvoiceExtractionResponse,
  ProcessingRunStatusResponse,
  UploadInvoiceResponse,
} from "../types";

export function UploadInvoicePage() {
  const [uploadResult, setUploadResult] = useState<UploadInvoiceResponse | null>(null);
  const [runStatus, setRunStatus] = useState<ProcessingRunStatusResponse | null>(null);
  const [invoiceDetails, setInvoiceDetails] = useState<InvoiceDetailsResponse | null>(null);
  const [extraction, setExtraction] = useState<InvoiceExtractionResponse | null>(null);
  const [pollError, setPollError] = useState<string | null>(null);

  useEffect(() => {
    if (!uploadResult) return;

    let cancelled = false;
    const poll = async () => {
      try {
        const status = await fetchProcessingRunStatus(
          uploadResult.invoiceId,
          uploadResult.processingRunId
        );
        if (cancelled) return;
        setRunStatus(status);

        if (status.status === "SUCCEEDED") {
          const [details, ext] = await Promise.all([
            fetchInvoiceDetails(uploadResult.invoiceId),
            fetchInvoiceExtraction(uploadResult.invoiceId),
          ]);
          if (cancelled) return;
          setInvoiceDetails(details);
          setExtraction(ext);
          return true;
        }

        if (status.status === "FAILED" || status.status === "CANCELLED") {
          return true;
        }
      } catch (err) {
        if (!cancelled) {
          setPollError(err instanceof Error ? err.message : "Failed to poll processing status");
        }
      }
      return false;
    };

    void poll();
    const interval = window.setInterval(async () => {
      const done = await poll();
      if (done) {
        window.clearInterval(interval);
      }
    }, 1500);

    return () => {
      cancelled = true;
      window.clearInterval(interval);
    };
  }, [uploadResult]);

  const handleUploadSuccess = (response: UploadInvoiceResponse) => {
    setUploadResult(response);
    setRunStatus(null);
    setInvoiceDetails(null);
    setExtraction(null);
    setPollError(null);
  };

  return (
    <div className="space-y-6">
      <PageHeader
        title="Upload Invoice"
        description="Submit vendor invoices in PDF format for text extraction (digital) or AI vision reading (scanned), then AI structuring."
      />

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
        <Card
          title="Invoice Document Upload"
          subtitle="Select or drop a single PDF invoice"
          className="lg:col-span-2"
        >
          <UploadDropzone onUploadSuccess={handleUploadSuccess} />
        </Card>

        <div className="space-y-6">
          <Card title="Upload Instructions" subtitle="Preparation guidelines">
            <ul className="space-y-2.5 text-xs leading-relaxed text-slate-600">
              <li className="flex items-start gap-2">
                <FileCheck2 className="mt-0.5 h-4 w-4 shrink-0 text-blue-600" />
                <span>Provide unencrypted vendor invoices in PDF format.</span>
              </li>
              <li className="flex items-start gap-2">
                <FileCheck2 className="mt-0.5 h-4 w-4 shrink-0 text-blue-600" />
                <span>Digital PDFs use PDFBox text extraction; the text is sent to the AI model.</span>
              </li>
              <li className="flex items-start gap-2">
                <FileCheck2 className="mt-0.5 h-4 w-4 shrink-0 text-blue-600" />
                <span>Scanned PDFs are rendered to page images and read by the vision-capable AI model.</span>
              </li>
              <li className="flex items-start gap-2">
                <FileCheck2 className="mt-0.5 h-4 w-4 shrink-0 text-blue-600" />
                <span>Tesseract OCR is optional: when enabled it independently corroborates evidence on scanned pages. Without it, scanned-page evidence stays unverified and goes to human review.</span>
              </li>
              <li className="flex items-start gap-2">
                <FileCheck2 className="mt-0.5 h-4 w-4 shrink-0 text-blue-600" />
                <span>Extracted values are candidates: matching, validation and the approval decision are made by deterministic rules, never by the AI.</span>
              </li>
            </ul>
          </Card>

          <Card title="Processing Status" subtitle="Live pipeline execution">
            {!uploadResult ? (
              <EmptyState
                icon={Cpu}
                title="No active upload"
                description="Upload a PDF invoice to track extraction stages and view results."
              />
            ) : (
              <div className="space-y-3 text-xs">
                <div className="flex items-center justify-between">
                  <span className="text-slate-500">Invoice ID</span>
                  <span className="font-mono font-medium text-slate-900">
                    #{uploadResult.invoiceId}
                  </span>
                </div>
                <div className="flex items-center justify-between">
                  <span className="text-slate-500">Processing Run</span>
                  <span className="font-mono font-medium text-slate-900">
                    #{uploadResult.processingRunId}
                  </span>
                </div>
                <div className="flex items-center justify-between">
                  <span className="text-slate-500">Status</span>
                  <StatusBadge
                    label={runStatus?.status ?? uploadResult.status}
                    variant={
                      runStatus?.status === "SUCCEEDED"
                        ? "success"
                        : runStatus?.status === "FAILED"
                        ? "danger"
                        : "info"
                    }
                  />
                </div>
                {runStatus?.currentStage && (
                  <div className="flex items-center justify-between">
                    <span className="text-slate-500">Stage</span>
                    <span className="font-mono text-slate-700">
                      {runStatus.currentStage}
                    </span>
                  </div>
                )}
                {runStatus && runStatus.status !== "SUCCEEDED" && runStatus.status !== "FAILED" && (
                  <div className="flex items-center gap-2 text-blue-600">
                    <Loader2 className="h-3.5 w-3.5 animate-spin" />
                    <span>Processing ({runStatus.progressPercentage ?? 0}%)...</span>
                  </div>
                )}
                {runStatus?.status === "FAILED" && (
                  <div className="rounded-lg border border-rose-200 bg-rose-50 p-3 text-rose-700">
                    <div className="flex items-center gap-1.5 font-semibold">
                      <AlertCircle className="h-4 w-4 shrink-0" />
                      <span>{runStatus.errorCode ?? "PROCESSING_FAILED"}</span>
                    </div>
                    <p className="mt-1">{runStatus.errorMessage}</p>
                  </div>
                )}
                {pollError && (
                  <p className="text-rose-600">{pollError}</p>
                )}
                <div className="flex flex-wrap gap-2 pt-2">
                  <button
                    type="button"
                    onClick={() => void openInvoiceDocument(uploadResult.invoiceId).catch(() => setPollError("Could not open the PDF."))}
                    className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 px-3 py-1.5 font-medium text-slate-700 hover:bg-slate-50"
                  >
                    <ExternalLink className="h-3.5 w-3.5" />
                    View Original PDF
                  </button>
                  <Link
                    to={`/invoices/${uploadResult.invoiceId}`}
                    className="inline-flex items-center rounded-lg bg-slate-900 px-3 py-1.5 font-medium text-white hover:bg-slate-800"
                  >
                    Open Details
                  </Link>
                </div>
              </div>
            )}
          </Card>
        </div>
      </div>

      {extraction && invoiceDetails && (
        <Card
          title="Extraction Results"
          subtitle={`Provider: ${extraction.aiProvider ?? "—"} (${extraction.aiModel ?? "—"}) • Status: ${extraction.extractionStatus}`}
          action={
            <div className="flex items-center gap-2">
              <CheckCircle2 className="h-4 w-4 text-emerald-600" />
              <StatusBadge
                label={
                  extraction.overallConfidence != null
                    ? `Confidence ${(extraction.overallConfidence * 100).toFixed(0)}%`
                    : "Confidence N/A"
                }
                variant="info"
              />
            </div>
          }
        >
          <div className="space-y-6">
            <div className="overflow-x-auto">
              <table className="min-w-full divide-y divide-slate-200 text-xs">
                <thead className="bg-slate-50">
                  <tr>
                    <th className="px-4 py-2.5 text-left font-semibold text-slate-500">Field</th>
                    <th className="px-4 py-2.5 text-left font-semibold text-slate-500">Normalized Value</th>
                    <th className="px-4 py-2.5 text-left font-semibold text-slate-500">Method</th>
                    <th className="px-4 py-2.5 text-left font-semibold text-slate-500">Page</th>
                    <th className="px-4 py-2.5 text-left font-semibold text-slate-500">Evidence</th>
                    <th className="px-4 py-2.5 text-left font-semibold text-slate-500">Status</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {extraction.fields.map((field) => (
                    <tr key={field.fieldName}>
                      <td className="px-4 py-2.5 font-mono font-medium text-slate-900">
                        {field.fieldName}
                      </td>
                      <td className="px-4 py-2.5 text-slate-800">
                        {field.normalizedValue ?? field.rawValue ?? "—"}
                      </td>
                      <td className="px-4 py-2.5 text-slate-500">{field.extractionMethod}</td>
                      <td className="px-4 py-2.5 text-slate-500">{field.sourcePage ?? "—"}</td>
                      <td className="max-w-xs truncate px-4 py-2.5 text-slate-500" title={field.evidenceQuote ?? ""}>
                        {field.evidenceQuote ?? "—"}
                        {field.evidenceQuote && (
                          <span className={`ml-1.5 text-[10px] font-medium ${field.evidenceVerified ? "text-emerald-600" : "text-amber-600"}`}>
                            ({field.evidenceVerified ? "verified" : "unverified"})
                          </span>
                        )}
                      </td>
                      <td className="px-4 py-2.5">
                        <StatusBadge
                          label={field.fieldStatus}
                          variant={field.fieldStatus === "EXTRACTED" ? "success" : "warning"}
                        />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            {extraction.items.length > 0 && (
              <div>
                <h3 className="mb-2 text-xs font-semibold uppercase tracking-wider text-slate-500">
                  Extracted Line Items ({extraction.items.length})
                </h3>
                <div className="overflow-x-auto">
                  <table className="min-w-full divide-y divide-slate-200 text-xs">
                    <thead className="bg-slate-50">
                      <tr>
                        <th className="px-4 py-2 text-left font-semibold text-slate-500">#</th>
                        <th className="px-4 py-2 text-left font-semibold text-slate-500">Description</th>
                        <th className="px-4 py-2 text-right font-semibold text-slate-500">Qty</th>
                        <th className="px-4 py-2 text-right font-semibold text-slate-500">Unit Price</th>
                        <th className="px-4 py-2 text-right font-semibold text-slate-500">Total</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {extraction.items.map((item) => (
                        <tr key={item.lineNumber}>
                          <td className="px-4 py-2 text-slate-500">{item.lineNumber}</td>
                          <td className="px-4 py-2 text-slate-900">{item.description ?? "—"}</td>
                          <td className="px-4 py-2 text-right tabular-nums text-slate-700">{item.quantity ?? "—"}</td>
                          <td className="px-4 py-2 text-right tabular-nums text-slate-700">{item.unitPrice ?? "—"}</td>
                          <td className="px-4 py-2 text-right tabular-nums font-medium text-slate-900">{item.lineTotal ?? "—"}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            )}
          </div>
        </Card>
      )}
    </div>
  );
}
