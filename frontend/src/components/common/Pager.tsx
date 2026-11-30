interface PagerProps {
  page: number;
  totalPages: number;
  totalElements: number;
  noun: string;
  onPage: (page: number) => void;
}

export function Pager({ page, totalPages, totalElements, noun, onPage }: PagerProps) {
  if (totalPages <= 1) {
    return (
      <p className="text-xs text-slate-500">
        {totalElements} {noun}
      </p>
    );
  }
  return (
    <div className="flex items-center justify-between text-xs text-slate-600">
      <span>
        Page {page + 1} of {totalPages} · {totalElements} {noun}
      </span>
      <div className="flex gap-2">
        <button type="button" disabled={page === 0} onClick={() => onPage(page - 1)} className="rounded-lg border border-slate-200 px-3 py-1.5 disabled:opacity-40">
          Previous
        </button>
        <button type="button" disabled={page + 1 >= totalPages} onClick={() => onPage(page + 1)} className="rounded-lg border border-slate-200 px-3 py-1.5 disabled:opacity-40">
          Next
        </button>
      </div>
    </div>
  );
}
