import { apiGet } from "./apiClient";
import type {
  DashboardFilters,
  DashboardSummary,
  DecisionAnalytics,
  ExceptionsResponse,
  ProcessingAnalytics,
  RecentInvoicesResponse,
  TrendsResponse,
  VendorOption,
} from "../types";

function filterParams(f: DashboardFilters): URLSearchParams {
  const p = new URLSearchParams();
  if (f.from) p.set("from", f.from);
  if (f.to) p.set("to", f.to);
  if (f.vendorId) p.set("vendorId", f.vendorId);
  if (f.decisionStatus) p.set("decisionStatus", f.decisionStatus);
  return p;
}

const get = <T,>(path: string, f: DashboardFilters, extra?: Record<string, string>) => {
  const p = filterParams(f);
  Object.entries(extra ?? {}).forEach(([k, v]) => p.set(k, v));
  const qs = p.toString();
  return apiGet<T>(`/api/v1/dashboard/${path}${qs ? `?${qs}` : ""}`);
};

export const fetchSummary = (f: DashboardFilters) => get<DashboardSummary>("summary", f);
export const fetchDecisionAnalytics = (f: DashboardFilters) => get<DecisionAnalytics>("decision-analytics", f);
export const fetchTrends = (f: DashboardFilters) => get<TrendsResponse>("invoice-trends", f);
export const fetchProcessing = (f: DashboardFilters) => get<ProcessingAnalytics>("processing-analytics", f);
export const fetchExceptions = (f: DashboardFilters) => get<ExceptionsResponse>("exceptions", f);
export const fetchVendorOptions = () => apiGet<VendorOption[]>("/api/v1/dashboard/vendors");

export interface RecentQuery {
  search: string;
  sort: "asc" | "desc";
  page: number;
  size: number;
}

export const fetchRecentInvoices = (f: DashboardFilters, q: RecentQuery) =>
  get<RecentInvoicesResponse>("recent-invoices", f, {
    ...(q.search.trim() ? { search: q.search.trim() } : {}),
    sort: q.sort,
    page: String(q.page),
    size: String(q.size),
  });
