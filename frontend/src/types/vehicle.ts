export interface VehicleCard {
  id: number;
  name: string;
  engine: string;
  imageUrl: string | null;
  ownerUsername?: string;
  ownedByCurrentUser?: boolean;
  year?: number | null;
  vehicleCatalogModelId?: number;
  modCount?: number;
  modificationsCount?: number | null;
  displacement?: number | null;
  acceleration0to100?: number | null;
  transmissionModel?: string | null;
  driveType?: string | null;
  powerGainPercentage?: number | null;

  factoryHorsePower: number;
  currentHorsePower: number;
  horsepowerDiff: number;
  horsepowerTrend: "POSITIVE" | "NEGATIVE" | "NEUTRAL";

  factoryTorque: number;
  currentTorque: number;
  torqueDiff: number;
  torqueTrend: "POSITIVE" | "NEGATIVE" | "NEUTRAL";

  factoryWeight: number;
  currentWeight: number;
  weightDiff: number;
  weightTrend: "POSITIVE" | "NEGATIVE" | "NEUTRAL";
}

export interface Modification {
  id: number;
  name: string;
  brand: string;
  category: string;
}

export interface VehicleDetail extends VehicleCard {}
