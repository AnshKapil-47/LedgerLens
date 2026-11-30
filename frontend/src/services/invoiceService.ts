import { apiGet, apiGetBlob, apiPost, apiUploadFile } from "./apiClient";
import type {
  InvoiceDetailsResponse,
  InvoiceExtractionResponse,
  MatchingResponse,
  ProcessingRunStatusResponse,
  UploadInvoiceResponse,
  ValidationResponse,
} from "../types";

export function uploadInvoicePdf(
  file: File,
  onProgress?: (percent: number) => void
): Promise<UploadInvoiceResponse> {
  return apiUploadFile<UploadInvoiceResponse>("/api/v1/invoices/upload", file, onProgress);
}

export function fetchInvoiceDetails(invoiceId: number): Promise<InvoiceDetailsResponse> {
  return apiGet<InvoiceDetailsResponse>(`/api/v1/invoices/${invoiceId}`);
}

export function fetchProcessingRunStatus(
  invoiceId: number,
  runId: number
): Promise<ProcessingRunStatusResponse> {
  return apiGet<ProcessingRunStatusResponse>(
    `/api/v1/invoices/${invoiceId}/processing-runs/${runId}`
  );
}

export function fetchInvoiceExtraction(
  invoiceId: number
): Promise<InvoiceExtractionResponse> {
  return apiGet<InvoiceExtractionResponse>(`/api/v1/invoices/${invoiceId}/extraction`);
}

/** The PDF endpoint requires the bearer token, so open it as an authenticated blob instead of a plain link. */
export async function openInvoiceDocument(invoiceId: number): Promise<void> {
  const blob = await apiGetBlob(`/api/v1/invoices/${invoiceId}/document`);
  const url = URL.createObjectURL(blob);
  window.open(url, "_blank", "noopener");
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}

export function runInvoiceMatching(invoiceId: number): Promise<MatchingResponse> {
  return apiPost<MatchingResponse>(`/api/v1/invoices/${invoiceId}/matching`);
}

export function fetchInvoiceMatches(invoiceId: number): Promise<MatchingResponse> {
  return apiGet<MatchingResponse>(`/api/v1/invoices/${invoiceId}/matches`);
}

export function runInvoiceValidation(invoiceId: number): Promise<ValidationResponse> {
  return apiPost<ValidationResponse>(`/api/v1/invoices/${invoiceId}/validation`);
}

export function fetchInvoiceValidation(invoiceId: number): Promise<ValidationResponse> {
  return apiGet<ValidationResponse>(`/api/v1/invoices/${invoiceId}/validation`);
}
