import type { TrendPoint } from "../../types";

/** Lightweight dependency-free SVG/CSS charts in the LedgerLens palette. */

export const CHART_COLORS = {
  uploaded: "#2563eb",
  approved: "#059669",
  pendingReview: "#d97706",
  rejected: "#e11d48",
  neutral: "#94a3b8",
};

// ------------------------------------------------------------------ line chart (daily trends)

const SERIES: { key: keyof Omit<TrendPoint, "date">; label: string; color: string }[] = [
  { key: "uploaded", label: "Uploaded", color: CHART_COLORS.uploaded },
  { key: "approved", label: "Approved", color: CHART_COLORS.approved },
  { key: "pendingReview", label: "Pending review", color: CHART_COLORS.pendingReview },
  { key: "rejected", label: "Rejected", color: CHART_COLORS.rejected },
];

export function TrendChart({ points }: { points: TrendPoint[] }) {
  const W = 640;
  const H = 220;
  const pad = { l: 36, r: 12, t: 12, b: 26 };
  const max = Math.max(1, ...points.flatMap((p) => SERIES.map((s) => p[s.key])));
  const niceMax = max <= 4 ? max : Math.ceil(max / 4) * 4;
  const x = (i: number) => pad.l + (points.length <= 1 ? (W - pad.l - pad.r) / 2 : (i * (W - pad.l - pad.r)) / (points.length - 1));
  const y = (v: number) => pad.t + (1 - v / niceMax) * (H - pad.t - pad.b);
  const ticks = [0, 0.5, 1].map((t) => Math.round(niceMax * t));
  const labelIdx = Array.from(new Set([0, Math.floor((points.length - 1) / 2), points.length - 1])).filter((i) => i >= 0);

  return (
    <div>
      <svg viewBox={`0 0 ${W} ${H}`} className="h-auto w-full" role="img" aria-label="Invoices per day">
        {ticks.map((t) => (
          <g key={t}>
            <line x1={pad.l} x2={W - pad.r} y1={y(t)} y2={y(t)} stroke="#e2e8f0" />
            <text x={pad.l - 6} y={y(t) + 3} textAnchor="end" fontSize="10" fill="#64748b">{t}</text>
          </g>
        ))}
        {SERIES.map((s) => (
          <g key={s.key}>
            <polyline fill="none" stroke={s.color} strokeWidth="2" strokeLinejoin="round" points={points.map((p, i) => `${x(i)},${y(p[s.key])}`).join(" ")} />
            {points.length <= 31 && points.map((p, i) => (
              <circle key={p.date} cx={x(i)} cy={y(p[s.key])} r="2.5" fill={s.color}>
                <title>{`${p.date} · ${s.label}: ${p[s.key]}`}</title>
              </circle>
            ))}
          </g>
        ))}
        {labelIdx.map((i) => (
          <text key={i} x={x(i)} y={H - 8} textAnchor={i === 0 ? "start" : i === points.length - 1 ? "end" : "middle"} fontSize="10" fill="#64748b">
            {points[i].date}
          </text>
        ))}
      </svg>
      <ul className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-xs text-slate-600">
        {SERIES.map((s) => (
          <li key={s.key} className="flex items-center gap-1.5">
            <span className="inline-block h-2 w-3 rounded-sm" style={{ background: s.color }} />
            {s.label}
          </li>
        ))}
      </ul>
    </div>
  );
}

// ------------------------------------------------------------------ donut (decision distribution)

export interface Slice {
  label: string;
  value: number;
  color: string;
}

export function DonutChart({ slices, centerLabel }: { slices: Slice[]; centerLabel: string }) {
  const total = slices.reduce((s, x) => s + x.value, 0);
  const R = 52;
  const C = 2 * Math.PI * R;
  let offset = 0;
  return (
    <div className="flex flex-col items-center gap-3 sm:flex-row sm:items-center sm:justify-center">
      <svg viewBox="0 0 140 140" className="h-36 w-36 shrink-0" role="img" aria-label="Decision distribution">
        <circle cx="70" cy="70" r={R} fill="none" stroke="#f1f5f9" strokeWidth="18" />
        {total > 0 &&
          slices.filter((s) => s.value > 0).map((s) => {
            const len = (s.value / total) * C;
            const el = (
              <circle key={s.label} cx="70" cy="70" r={R} fill="none" stroke={s.color} strokeWidth="18"
                strokeDasharray={`${len} ${C - len}`} strokeDashoffset={-offset} transform="rotate(-90 70 70)">
                <title>{`${s.label}: ${s.value}`}</title>
              </circle>
            );
            offset += len;
            return el;
          })}
        <text x="70" y="68" textAnchor="middle" fontSize="20" fontWeight="600" fill="#0f172a">{total}</text>
        <text x="70" y="84" textAnchor="middle" fontSize="9" fill="#64748b">{centerLabel}</text>
      </svg>
      <ul className="space-y-1.5 text-xs text-slate-700">
        {slices.map((s) => (
          <li key={s.label} className="flex items-center gap-2">
            <span className="inline-block h-2.5 w-2.5 rounded-sm" style={{ background: s.color }} />
            <span>{s.label}</span>
            <span className="ml-auto pl-4 font-medium tabular-nums">{s.value}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}

// ------------------------------------------------------------------ horizontal bars

export interface BarItem {
  label: string;
  value: number;
  color: string;
  title?: string;
}

export function HBarList({ items }: { items: BarItem[] }) {
  const max = Math.max(1, ...items.map((i) => i.value));
  return (
    <ul className="space-y-2.5">
      {items.map((i) => (
        <li key={i.label} title={i.title}>
          <div className="mb-1 flex items-center justify-between text-xs text-slate-700">
            <span className="truncate pr-2">{i.label}</span>
            <span className="font-medium tabular-nums">{i.value}</span>
          </div>
          <div className="h-2 overflow-hidden rounded-full bg-slate-100">
            <div className="h-full rounded-full" style={{ width: `${(i.value / max) * 100}%`, background: i.color }} />
          </div>
        </li>
      ))}
    </ul>
  );
}
