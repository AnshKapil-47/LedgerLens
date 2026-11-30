import { useCallback, useEffect, useState } from "react";
import { fetchBackendHealth } from "../services/healthService";
import type { HealthResponse } from "../types";

export type ConnectionState = "checking" | "connected" | "disconnected";

export function useBackendHealth() {
  const [state, setState] = useState<ConnectionState>("checking");
  const [health, setHealth] = useState<HealthResponse | null>(null);

  const checkHealth = useCallback(async () => {
    setState("checking");
    try {
      const data = await fetchBackendHealth();
      setHealth(data);
      setState("connected");
    } catch {
      setHealth(null);
      setState("disconnected");
    }
  }, []);

  useEffect(() => {
    void checkHealth();
  }, [checkHealth]);

  return { state, health, refresh: checkHealth };
}
