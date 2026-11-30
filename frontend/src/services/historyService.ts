import { apiGet } from "./apiClient";
import type { InvoiceSummary, PageResponse, ProcessingRunSummary } from "../types";

function query(params: Record<string, string | number | undefined | null>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== "") search.set(key, String(value));
  }
  const text = search.toString();
  return text ? `?${text}` : "";
}

/** Invoice history: every persisted invoice (including failed ones) from the same database the dashboard counts. */
export function listInvoices(params: {
  q?: string;
  processingStatus?: string;
  decisionStatus?: string;
  sort?: string;
  direction?: "asc" | "desc";
  page?: number;
  size?: number;
}) {
  return apiGet<PageResponse<InvoiceSummary>>(`/api/v1/invoices${query(params)}`);
}

export function listProcessingRuns(params: { q?: string; status?: string; page?: number; size?: number }) {
  return apiGet<PageResponse<ProcessingRunSummary>>(`/api/v1/processing-runs${query(params)}`);
}
