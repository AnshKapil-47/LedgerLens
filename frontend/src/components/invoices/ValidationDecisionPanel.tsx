import { StatusBadge, type BadgeVariant } from "../common/StatusBadge";
import type { ValidationCheckDto, ValidationResponse } from "../../types";

const DECISION_VARIANT: Record<ValidationResponse["decisionStatus"], BadgeVariant> = {
  APPROVED: "success",
  PENDING_REVIEW: "warning",
  REJECTED: "danger",
  PENDING: "neutral",
};

const RESULT_VARIANT: Record<ValidationCheckDto["result"], BadgeVariant> = {
  PASSED: "success",
  FAILED: "danger",
  WARNING: "warning",
  SKIPPED: "neutral",
};

function CheckRow({ check }: { check: ValidationCheckDto }) {
  const evidence = check.evidence && Object.keys(check.evidence).length > 0 ? check.evidence : null;
  return (
    <div className="rounded-lg border border-slate-200 px-3 py-2.5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <span className="font-medium text-slate-900">{check.checkName}</span>{" "}
          <span className="font-mono text-[10px] text-slate-400">{check.checkCode}</span>
        </div>
        <div className="flex items-center gap-1.5">
          <StatusBadge label={check.severity} variant="neutral" />
          <StatusBadge label={check.result} variant={RESULT_VARIANT[check.result]} />
        </div>
      </div>
      {(check.expectedValue || check.actualValue) && (
        <dl className="mt-1.5 grid grid-cols-2 gap-3 text-slate-600">
          <div>
            <dt className="text-slate-400">Expected</dt>
            <dd className="break-words">{check.expectedValue ?? "—"}</dd>
          </div>
          <div>
            <dt className="text-slate-400">Actual</dt>
            <dd className="break-words">{check.actualValue ?? "—"}</dd>
          </div>
        </dl>
      )}
      {check.message && <p className="mt-1.5 text-slate-700">{check.message}</p>}
      {evidence && (
        <details className="mt-1.5">
          <summary className="cursor-pointer text-slate-500 hover:text-slate-800">Evidence</summary>
          <pre className="mt-1 overflow-x-auto rounded bg-slate-50 p-2 text-[11px] text-slate-700">
            {JSON.stringify(evidence, null, 2)}
          </pre>
        </details>
      )}
    </div>
  );
}

export function ValidationDecisionPanel({ validation }: { validation: ValidationResponse }) {
  const groups: Array<{ title: string; checks: ValidationCheckDto[] }> = [
    { title: "Failed", checks: validation.failedChecks },
    { title: "Warnings", checks: validation.warningChecks },
    { title: "Skipped", checks: validation.skippedChecks },
    { title: "Passed", checks: validation.passedChecks },
  ];

  return (
    <div className="space-y-4 text-xs">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <span className="text-slate-500">Decision</span>
          <StatusBadge
            label={validation.decisionStatus}
            variant={DECISION_VARIANT[validation.decisionStatus]}
          />
        </div>
        <span className="text-slate-500">
          Evaluated {new Date(validation.evaluatedAt).toLocaleString()} · {validation.summary.passed} passed,{" "}
          {validation.summary.failed} failed, {validation.summary.warnings} warnings, {validation.summary.skipped} skipped
        </span>
      </div>

      <div>
        <h4 className="mb-1.5 font-semibold text-slate-700">Explanation</h4>
        <ul className="list-disc space-y-1 pl-5 text-slate-700">
          {validation.decisionReasons.map((reason) => (
            <li key={reason}>{reason}</li>
          ))}
        </ul>
      </div>

      {groups
        .filter((g) => g.checks.length > 0)
        .map((g) => (
          <div key={g.title}>
            <h4 className="mb-1.5 font-semibold text-slate-700">
              {g.title} ({g.checks.length})
            </h4>
            <div className="space-y-2">
              {g.checks.map((check) => (
                <CheckRow key={check.checkCode} check={check} />
              ))}
            </div>
          </div>
        ))}
    </div>
  );
}
