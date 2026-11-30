import { Menu, RefreshCw } from "lucide-react";
import { useBackendHealth } from "../../hooks/useBackendHealth";
import { StatusBadge } from "../common/StatusBadge";

interface TopbarProps {
  onOpenMenu: () => void;
}

export function Topbar({ onOpenMenu }: TopbarProps) {
  const { state, health, refresh } = useBackendHealth();

  const statusConfig = {
    checking: { label: "API: Waking up...", variant: "neutral" as const },
    connected: {
      label: `API: ${health?.status?.toUpperCase() ?? "OK"}`,
      variant: "success" as const,
    },
    disconnected: { label: "API: Offline / Sleeping", variant: "warning" as const },
  }[state];

  return (
    <header className="sticky top-0 z-20 flex h-16 items-center justify-between border-b border-slate-200 bg-white px-4 sm:px-6">
      <div className="flex items-center gap-3">
        <button
          type="button"
          onClick={onOpenMenu}
          className="rounded-lg p-2 text-slate-500 hover:bg-slate-100 hover:text-slate-700 lg:hidden"
          aria-label="Open navigation"
        >
          <Menu className="h-5 w-5" />
        </button>
        <div className="hidden sm:block">
          <span className="text-xs font-medium text-slate-500">
            Accounts Payable Automation Platform
          </span>
        </div>
      </div>

      <div className="flex items-center gap-2.5">
        <StatusBadge label="Public Showcase" variant="info" />
        <StatusBadge label={statusConfig.label} variant={statusConfig.variant} />
        <button
          type="button"
          onClick={() => void refresh()}
          className="rounded-lg border border-slate-200 p-1.5 text-slate-500 hover:bg-slate-50 hover:text-slate-700"
          title="Refresh backend health status"
          aria-label="Refresh backend health status"
        >
          <RefreshCw className="h-3.5 w-3.5" />
        </button>
      </div>
    </header>
  );
}
