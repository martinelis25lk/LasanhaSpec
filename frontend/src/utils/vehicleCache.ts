import type { VehicleCard } from "../types/vehicle";

let cachedVehicles: VehicleCard[] | null = null;
let cacheTimestamp = 0;

export const VEHICLE_CACHE_TTL = 30 * 1000;

export function getCachedVehicles(): VehicleCard[] | null {
  if (cachedVehicles !== null && Date.now() - cacheTimestamp < VEHICLE_CACHE_TTL) {
    return cachedVehicles;
  }
  return null;
}

export function setCachedVehicles(vehicles: VehicleCard[]) {
  cachedVehicles = vehicles;
  cacheTimestamp = Date.now();
}

export function clearVehicleCache() {
  cachedVehicles = null;
  cacheTimestamp = 0;
}
