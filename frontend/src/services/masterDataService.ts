import { apiGet, apiPost } from "./apiClient";
import type {
  CreatePurchaseOrderRequest,
  CreateVendorRequest,
  PageResponse,
  PurchaseOrderDetail,
  PurchaseOrderSummary,
  Vendor,
} from "../types";

function query(params: Record<string, string | number | undefined | null>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== "") search.set(key, String(value));
  }
  const text = search.toString();
  return text ? `?${text}` : "";
}

export function listVendors(params: { q?: string; status?: string; page?: number; size?: number }) {
  return apiGet<PageResponse<Vendor>>(`/api/v1/vendors${query(params)}`);
}

export function createVendor(request: CreateVendorRequest) {
  return apiPost<Vendor>("/api/v1/vendors", request);
}

export function listPurchaseOrders(params: { q?: string; vendorId?: number; status?: string; page?: number; size?: number }) {
  return apiGet<PageResponse<PurchaseOrderSummary>>(`/api/v1/purchase-orders${query(params)}`);
}

export function fetchPurchaseOrder(id: number) {
  return apiGet<PurchaseOrderDetail>(`/api/v1/purchase-orders/${id}`);
}

export function createPurchaseOrder(request: CreatePurchaseOrderRequest) {
  return apiPost<PurchaseOrderDetail>("/api/v1/purchase-orders", request);
}
