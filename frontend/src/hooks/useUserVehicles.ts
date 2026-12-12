import { useState, useEffect, useCallback, useRef } from "react";
import { getUserVehicles } from "../api/vehicleApi";
import type { VehicleCard } from "../types/vehicle";
import {
  clearVehicleCache,
  getCachedVehicles,
  setCachedVehicles,
} from "../utils/vehicleCache";

export { clearVehicleCache };

export function useUserVehicles() {
  const initialCache = getCachedVehicles();

  const [vehicles, setVehicles] = useState<VehicleCard[]>(initialCache ?? []);
  const [loading, setLoading] = useState(initialCache === null);
  const [error, setError] = useState(false);
  const mounted = useRef(true);

  const fetchVehicles = useCallback(async (forceRefresh = false) => {
    const validCache = getCachedVehicles();

    if (!forceRefresh && validCache !== null) {
      setVehicles(validCache);
      setLoading(false);
      return;
    }

    setLoading(true);
    setError(false);
    try {
      const data = await getUserVehicles();
      setCachedVehicles(data);
      if (mounted.current) {
        setVehicles(data);
      }
    } catch (err) {
      console.error("Erro ao carregar veículos:", err);
      if (mounted.current) {
        setError(true);
      }
    } finally {
      if (mounted.current) {
        setLoading(false);
      }
    }
  }, []);

  useEffect(() => {
    mounted.current = true;
    fetchVehicles();
    return () => {
      mounted.current = false;
    };
  }, [fetchVehicles]);

  function refetch() {
    clearVehicleCache();
    fetchVehicles(true);
  }

  return { vehicles, loading, error, refetch };
}
