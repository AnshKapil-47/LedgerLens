import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError } from "../services/apiClient";
import {
  fetchDecisionAnalytics,
  fetchExceptions,
  fetchProcessing,
  fetchRecentInvoices,
  fetchSummary,
  fetchTrends,
  type RecentQuery,
} from "../services/dashboardService";
import type {
  DashboardFilters,
  DashboardSummary,
  DecisionAnalytics,
  ExceptionsResponse,
  ProcessingAnalytics,
  RecentInvoicesResponse,
  TrendsResponse,
} from "../types";

export const POLL_INTERVAL_MS = 30_000;

export interface DashboardData {
  summary: DashboardSummary | null;
  decisions: DecisionAnalytics | null;
  trends: TrendsResponse | null;
  processing: ProcessingAnalytics | null;
  exceptions: ExceptionsResponse | null;
  recent: RecentInvoicesResponse | null;
}

const EMPTY: DashboardData = { summary: null, decisions: null, trends: null, processing: null, exceptions: null, recent: null };

/**
 * Loads every dashboard section and refreshes it every 30 s. Guarantees: at most one refresh in flight (a tick is
 * skipped while one is running or the tab is hidden), responses for superseded filters are discarded, previous data
 * stays visible if a refresh fails, and the timer is removed on unmount.
 */
export function useDashboardData(filters: DashboardFilters, recentQuery: RecentQuery, enabled: boolean) {
  const [data, setData] = useState<DashboardData>(EMPTY);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [updatedAt, setUpdatedAt] = useState<Date | null>(null);
  const inFlight = useRef(false);
  const generation = useRef(0);
  const latest = useRef({ filters, recentQuery });
  latest.current = { filters, recentQuery };

  const refresh = useCallback(async (force = false) => {
    if (inFlight.current && !force) return;
    const gen = ++generation.current;
    inFlight.current = true;
    const { filters: f, recentQuery: q } = latest.current;
    try {
      const [summary, decisions, trends, processing, exceptions, recent] = await Promise.all([
        fetchSummary(f), fetchDecisionAnalytics(f), fetchTrends(f), fetchProcessing(f), fetchExceptions(f), fetchRecentInvoices(f, q),
      ]);
      if (gen !== generation.current) return; // a newer request superseded this one
      setData({ summary, decisions, trends, processing, exceptions, recent });
      setError(null);
      setUpdatedAt(new Date());
    } catch (err) {
      if (gen !== generation.current) return;
      setError(err instanceof ApiError ? err.message : "Could not load the dashboard.");
    } finally {
      if (gen === generation.current) {
        inFlight.current = false;
        setLoading(false);
      }
    }
  }, []);

  // reload whenever the filters or the recent-table query change
  const key = JSON.stringify([filters, recentQuery]);
  useEffect(() => {
    if (!enabled) return;
    setLoading(true);
    void refresh(true);
  }, [key, enabled, refresh]);

  // polling
  useEffect(() => {
    if (!enabled) return;
    const id = setInterval(() => {
      if (!document.hidden) void refresh();
    }, POLL_INTERVAL_MS);
    return () => clearInterval(id);
  }, [enabled, refresh]);

  return { data, loading, error, updatedAt, reload: () => void refresh(true) };
}
