import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError } from "../services/apiClient";
import type { PageResponse } from "../types";

/** Loads one page; keeps loading / error / data distinct so a failure can never render as "no records". */
export function usePagedQuery<T>(fetcher: () => Promise<PageResponse<T>>, deps: unknown[]) {
  const [data, setData] = useState<PageResponse<T> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [tick, setTick] = useState(0);
  const latest = useRef(0);

  useEffect(() => {
    const requestId = ++latest.current;
    setLoading(true);
    setError(null);
    fetcher()
      .then((result) => {
        if (requestId === latest.current) setData(result);
      })
      .catch((e: unknown) => {
        if (requestId !== latest.current) return;
        setData(null);
        setError(e instanceof ApiError ? e.message : "Could not reach the server.");
      })
      .finally(() => {
        if (requestId === latest.current) setLoading(false);
      });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, tick]);

  const reload = useCallback(() => setTick((t) => t + 1), []);
  return { data, error, loading, reload };
}
