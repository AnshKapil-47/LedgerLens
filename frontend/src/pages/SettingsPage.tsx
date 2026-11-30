import { useState } from "react";
import { RefreshCw, Server } from "lucide-react";
import { Card } from "../components/common/Card";
import { PageHeader } from "../components/common/PageHeader";
import { StatusBadge } from "../components/common/StatusBadge";
import { useBackendHealth } from "../hooks/useBackendHealth";
import { fetchBackendReadiness } from "../services/healthService";
import type { ReadinessResponse } from "../types";

export function SettingsPage() {
  const { state, health, refresh } = useBackendHealth();
  const [readiness, setReadiness] = useState<ReadinessResponse | null>(null);
  const [readinessError, setReadinessError] = useState<string | null>(null);
  const [checkingReadiness, setCheckingReadiness] = useState(false);

  const handleCheckReadiness = async () => {
    setCheckingReadiness(true);
    setReadinessError(null);
    try {
      const data = await fetchBackendReadiness();
      setReadiness(data);
    } catch (err) {
      setReadiness(null);
      setReadinessError(
        err instanceof Error ? err.message : "Readiness check failed"
      );
    } finally {
      setCheckingReadiness(false);
    }
  };

  return (
    <div className="space-y-6">
      <PageHeader
        title="Settings"
        description="Platform configuration placeholders and live environment diagnostics."
      />

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <Card
          title="Backend & Database Diagnostics"
          subtitle="Live connectivity check against FastAPI and PostgreSQL"
          action={
            <button
              type="button"
              onClick={() => {
                void refresh();
                void handleCheckReadiness();
              }}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              Test Connection
            </button>
          }
        >
          <div className="space-y-4 text-xs">
            <div className="flex items-center justify-between rounded-lg bg-slate-50 px-4 py-3">
              <div className="flex items-center gap-2.5">
                <Server className="h-4 w-4 text-slate-500" />
                <span className="font-medium text-slate-700">Backend Liveness</span>
              </div>
              <StatusBadge
                label={
                  state === "connected"
                    ? `${health?.service ?? "API"} (${health?.version ?? ""})`
                    : state === "checking"
                    ? "Checking..."
                    : "Unavailable"
                }
                variant={
                  state === "connected"
                    ? "success"
                    : state === "checking"
                    ? "neutral"
                    : "warning"
                }
              />
            </div>

            <div className="flex items-center justify-between rounded-lg bg-slate-50 px-4 py-3">
              <span className="font-medium text-slate-700">
                PostgreSQL Readiness
              </span>
              {checkingReadiness ? (
                <StatusBadge label="Checking..." variant="neutral" />
              ) : readiness ? (
                <StatusBadge
                  label={`${readiness.status} (db: ${readiness.database})`}
                  variant="success"
                />
              ) : readinessError ? (
                <StatusBadge label={readinessError} variant="danger" />
              ) : (
                <StatusBadge label="Click Test Connection" variant="neutral" />
              )}
            </div>
          </div>
        </Card>

        <Card
          title="Workspace Preferences"
          subtitle="Tolerance rules, approval thresholds, and notifications"
        >
          <p className="text-xs leading-relaxed text-slate-500">
            Business configuration options (tolerance thresholds, auto-approval
            limits, and notification settings) will be added in future phases.
          </p>
        </Card>
      </div>
    </div>
  );
}
