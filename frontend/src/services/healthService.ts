import { apiGet } from "./apiClient";
import type { HealthResponse, ReadinessResponse } from "../types";

export function fetchBackendHealth(): Promise<HealthResponse> {
  return apiGet<HealthResponse>("/api/v1/health");
}

export function fetchBackendReadiness(): Promise<ReadinessResponse> {
  return apiGet<ReadinessResponse>("/api/v1/health/ready");
}
