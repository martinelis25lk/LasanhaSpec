import { useCallback, useEffect, useState } from "react";
import VehicleCard from "../components/VehicleCard/VehicleCard";
import { EmptyState, ErrorState } from "../components/StateViews/StateViews";
import { getFeedVehicles } from "../api/vehicleApi";
import type { VehicleCard as VehicleCardType } from "../types/vehicle";
import "./GaragePage.css";

const FEED_PAGE_SIZE = 20;

export default function FeedPage() {
  const [vehicles, setVehicles] = useState<VehicleCardType[]>([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(false);

  const loadFeed = useCallback(async (targetPage: number) => {
    setLoading(true);
    setError(false);
    try {
      const data = await getFeedVehicles(targetPage, FEED_PAGE_SIZE);
      setVehicles(data.content ?? []);
      setTotalPages(data.totalPages ?? 0);
      setTotalElements(data.totalElements ?? 0);
    } catch (err) {
      console.error("Erro ao carregar feed:", err);
      setError(true);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadFeed(page);
  }, [page, loadFeed]);

  function handlePageChange(nextPage: number) {
    setPage(nextPage);
    window.scrollTo({ top: 0, behavior: "smooth" });
  }

  return (
    <div className="garage-page">
      <div className="garage-header">
        <div className="garage-header-text">
          <h1>Feed</h1>
          <p>Garagens da comunidade</p>
        </div>
        {!loading && !error && totalElements > 0 && (
          <div className="garage-header-right">
            <span className="garage-count">{totalElements} veículos</span>
          </div>
        )}
      </div>

      {loading ? (
        <div className="garage-loading">
          <div className="garage-spinner" />
          <p>Carregando feed...</p>
        </div>
      ) : error ? (
        <ErrorState
          message="Não foi possível carregar o feed."
          onRetry={() => loadFeed(page)}
        />
      ) : vehicles.length === 0 ? (
        <EmptyState
          icon="🚗"
          title="Nenhuma garagem por aqui ainda"
          description="Quando a comunidade adicionar veículos, eles aparecem aqui. Que tal ser o primeiro? Adicione um veículo na sua garagem."
        />
      ) : (
        <>
          <div className="garage-list">
            {vehicles.map((vehicle) => (
              <VehicleCard key={vehicle.id} vehicle={vehicle} />
            ))}
          </div>

          {totalPages > 1 && (
            <div className="feed-pagination">
              <button
                type="button"
                className="feed-pagination-btn"
                disabled={page === 0}
                onClick={() => handlePageChange(page - 1)}
              >
                ← Anterior
              </button>
              <span className="feed-pagination-info">
                Página {page + 1} de {totalPages}
              </span>
              <button
                type="button"
                className="feed-pagination-btn"
                disabled={page + 1 >= totalPages}
                onClick={() => handlePageChange(page + 1)}
              >
                Próxima →
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
}