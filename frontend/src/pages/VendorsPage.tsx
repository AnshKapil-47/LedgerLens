import { useState, type FormEvent } from "react";
import { Building2, Plus, Search } from "lucide-react";
import { Card } from "../components/common/Card";
import { DataTable, type ColumnDef } from "../components/common/DataTable";
import { ErrorAlert } from "../components/common/ErrorAlert";
import { PageHeader } from "../components/common/PageHeader";
import { Pager } from "../components/common/Pager";
import { StatusBadge, type BadgeVariant } from "../components/common/StatusBadge";
import { usePagedQuery } from "../hooks/usePagedQuery";
import { ApiError } from "../services/apiClient";
import { createVendor, listVendors } from "../services/masterDataService";
import type { Vendor, VendorStatus } from "../types";
import { formatDate } from "../utils/format";

const STATUS_VARIANT: Record<string, BadgeVariant> = {
  ACTIVE: "success",
  PENDING: "warning",
  INACTIVE: "neutral",
  BLOCKED: "danger",
};

const COLUMNS: ColumnDef<Vendor>[] = [
  { key: "vendorCode", header: "Vendor Code", render: (v) => v.vendorCode ?? "—" },
  { key: "legalName", header: "Vendor Name", render: (v) => <span className="font-medium text-slate-900">{v.legalName}</span> },
  { key: "taxIdentifier", header: "Tax ID", render: (v) => v.taxIdentifier ?? "—" },
  { key: "email", header: "Email", render: (v) => v.email ?? "—" },
  { key: "countryCode", header: "Country", render: (v) => v.countryCode ?? "—" },
  { key: "status", header: "Status", render: (v) => <StatusBadge label={v.status} variant={STATUS_VARIANT[v.status] ?? "neutral"} /> },
  { key: "createdAt", header: "Created", render: (v) => formatDate(v.createdAt.slice(0, 10)) },
];

const EMPTY_FORM = { legalName: "", vendorCode: "", email: "", phone: "", taxIdentifier: "", countryCode: "", status: "ACTIVE" as VendorStatus };

export function VendorsPage() {
  const [searchInput, setSearchInput] = useState("");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(0);
  const [showForm, setShowForm] = useState(false);
  const [form, setForm] = useState(EMPTY_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const { data, error, loading, reload } = usePagedQuery(() => listVendors({ q, page, size: 20 }), [q, page]);

  function set<K extends keyof typeof EMPTY_FORM>(key: K, value: (typeof EMPTY_FORM)[K]) {
    setForm((f) => ({ ...f, [key]: value }));
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    setFormError(null);
    setSuccess(null);
    if (form.legalName.trim() === "") {
      setFormError("Vendor legal name is required.");
      return;
    }
    if (form.countryCode !== "" && !/^[A-Za-z]{2}$/.test(form.countryCode)) {
      setFormError("Country must be a 2-letter ISO code, for example GB or US.");
      return;
    }
    setSaving(true);
    try {
      const created = await createVendor({
        legalName: form.legalName.trim(),
        vendorCode: form.vendorCode.trim() || undefined,
        email: form.email.trim() || undefined,
        phone: form.phone.trim() || undefined,
        taxIdentifier: form.taxIdentifier.trim() || undefined,
        countryCode: form.countryCode.trim() || undefined,
        status: form.status,
      });
      setSuccess(`Vendor "${created.legalName}" created.`);
      setForm(EMPTY_FORM);
      setShowForm(false);
      setPage(0);
      reload();
    } catch (err) {
      setFormError(err instanceof ApiError ? err.message : "Could not create the vendor.");
    } finally {
      setSaving(false);
    }
  }

  const input = "mt-1 block w-full rounded-lg border border-slate-300 px-3 py-2 text-sm";

  return (
    <div className="space-y-6">
      <PageHeader
        title="Vendors"
        description="Approved vendor directory. Invoices are matched to these vendors by name."
        actions={
          <button type="button" onClick={() => { setShowForm((s) => !s); setFormError(null); }} className="inline-flex items-center gap-2 rounded-lg bg-slate-900 px-4 py-2 text-xs font-medium text-white shadow-sm hover:bg-slate-800">
            <Plus className="h-3.5 w-3.5" />
            Create Vendor
          </button>
        }
      />

      {success && <div role="status" className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-xs text-emerald-700">{success}</div>}

      {showForm && (
        <Card title="New vendor" subtitle="The legal name must match the name printed on the vendor's invoices.">
          <form onSubmit={submit} className="space-y-4" noValidate>
            {formError && <ErrorAlert message={formError} />}
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <label className="text-xs font-medium text-slate-600 sm:col-span-2">
                Legal name *
                <input value={form.legalName} onChange={(e) => set("legalName", e.target.value)} maxLength={255} className={input} placeholder="Northstar Office Supplies Ltd" />
              </label>
              <label className="text-xs font-medium text-slate-600">
                Vendor code
                <input value={form.vendorCode} onChange={(e) => set("vendorCode", e.target.value)} maxLength={64} className={input} placeholder="NSOS-001" />
              </label>
              <label className="text-xs font-medium text-slate-600">
                Status
                <select value={form.status} onChange={(e) => set("status", e.target.value as VendorStatus)} className={input}>
                  <option value="ACTIVE">Active</option>
                  <option value="PENDING">Pending onboarding</option>
                  <option value="INACTIVE">Inactive</option>
                  <option value="BLOCKED">Blocked</option>
                </select>
              </label>
              <label className="text-xs font-medium text-slate-600">
                Email
                <input type="email" value={form.email} onChange={(e) => set("email", e.target.value)} maxLength={255} className={input} />
              </label>
              <label className="text-xs font-medium text-slate-600">
                Phone
                <input value={form.phone} onChange={(e) => set("phone", e.target.value)} maxLength={50} className={input} />
              </label>
              <label className="text-xs font-medium text-slate-600">
                Tax ID
                <input value={form.taxIdentifier} onChange={(e) => set("taxIdentifier", e.target.value)} maxLength={64} className={input} />
              </label>
              <label className="text-xs font-medium text-slate-600">
                Country (ISO code)
                <input value={form.countryCode} onChange={(e) => set("countryCode", e.target.value)} maxLength={2} className={input} placeholder="GB" />
              </label>
            </div>
            <div className="flex gap-2">
              <button type="submit" disabled={saving} className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-medium text-white hover:bg-slate-800 disabled:opacity-50">
                {saving ? "Saving…" : "Save vendor"}
              </button>
              <button type="button" onClick={() => setShowForm(false)} className="rounded-lg border border-slate-200 px-4 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50">
                Cancel
              </button>
            </div>
          </form>
        </Card>
      )}

      <form onSubmit={(e) => { e.preventDefault(); setPage(0); setQ(searchInput.trim()); }} className="flex flex-wrap items-end gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
        <label className="min-w-[14rem] flex-1 text-xs font-medium text-slate-600">
          Search vendor name or code
          <input value={searchInput} onChange={(e) => setSearchInput(e.target.value)} maxLength={100} className={input} />
        </label>
        <button type="submit" className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-2 text-xs font-medium text-white hover:bg-slate-800">
          <Search className="h-3.5 w-3.5" />
          Search
        </button>
      </form>

      {error ? (
        <ErrorAlert message={`Could not load vendors: ${error}`} onRetry={reload} />
      ) : loading && !data ? (
        <p className="rounded-xl border border-slate-200 bg-white p-6 text-sm text-slate-500" role="status">Loading vendors…</p>
      ) : (
        <DataTable
          columns={COLUMNS}
          data={data?.items ?? []}
          emptyIcon={Building2}
          emptyTitle={q ? "No vendors match your search" : "No vendors yet"}
          emptyDescription={q ? "Try a different name or code." : "Create the first vendor with the Create Vendor button."}
        />
      )}
      {data && !error && <Pager page={data.page} totalPages={data.totalPages} totalElements={data.totalElements} noun="vendors" onPage={setPage} />}
    </div>
  );
}
