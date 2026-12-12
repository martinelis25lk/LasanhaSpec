import { Navigate, Outlet } from "react-router-dom";
import { clearVehicleCache } from "../utils/vehicleCache";

function isTokenExpired(token: string): boolean {
  try {
    const parts = token.split(".");
    if (parts.length !== 3) return true;
    const base64 = parts[1].replace(/-/g, "+").replace(/_/g, "/");
    const payload = JSON.parse(atob(base64)) as { exp?: number };
    if (typeof payload.exp === "number") {
      return Date.now() >= payload.exp * 1000;
    }
    return false;
  } catch {
    return true;
  }
}

export default function ProtectedRoute() {
  const token = localStorage.getItem("token");

  if (!token || isTokenExpired(token)) {
    if (token) {
      localStorage.removeItem("token");
      clearVehicleCache();
    }
    return <Navigate to="/login" replace />;
  }

  return <Outlet />;
}
