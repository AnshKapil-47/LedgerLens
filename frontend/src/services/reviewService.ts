import { apiGet, apiPatch, apiPost } from "./apiClient";
import type {
  CorrectionRequestBody,
  CorrectionResponse,
  DecisionResponse,
  DecisionStatus,
  ReviewDetailResponse,
  ReviewHistoryItem,
  ReviewQueuePage,
} from "../types";

export interface QueueQuery {
  decision?: DecisionStatus | "";
  search?: string;
  page?: number;
  size?: number;
  sort?: "asc" | "desc";
}

export function fetchReviewQueue(q: QueueQuery): Promise<ReviewQueuePage> {
  const params = new URLSearchParams();
  if (q.decision) params.set("decision", q.decision);
  if (q.search?.trim()) params.set("search", q.search.trim());
  params.set("page", String(q.page ?? 0));
  params.set("size", String(q.size ?? 20));
  params.set("sort", q.sort ?? "desc");
  return apiGet<ReviewQueuePage>(`/api/v1/reviews/queue?${params.toString()}`);
}

export const fetchReview = (invoiceId: number) =>
  apiGet<ReviewDetailResponse>(`/api/v1/reviews/${invoiceId}`);

export const fetchReviewHistory = (invoiceId: number) =>
  apiGet<ReviewHistoryItem[]>(`/api/v1/reviews/${invoiceId}/history`);

export const correctField = (invoiceId: number, body: CorrectionRequestBody) =>
  apiPatch<CorrectionResponse>(`/api/v1/reviews/${invoiceId}/fields`, body);

export const approveInvoice = (invoiceId: number, comment: string) =>
  apiPost<DecisionResponse>(`/api/v1/reviews/${invoiceId}/approve`, { comment: comment.trim() || null });

export const rejectInvoice = (invoiceId: number, reason: string) =>
  apiPost<DecisionResponse>(`/api/v1/reviews/${invoiceId}/reject`, { reason });

export const overrideDecision = (invoiceId: number, targetDecision: "APPROVED" | "REJECTED", reason: string) =>
  apiPost<DecisionResponse>(`/api/v1/reviews/${invoiceId}/override`, { targetDecision, reason });
