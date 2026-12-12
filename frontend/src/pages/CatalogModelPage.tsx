import { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import {
  getCatalogVehicleFipeHistory,
  getCatalogVehiclePage,
} from "../api/vehicleApi";
import { ErrorState } from "../components/StateViews/StateViews";
import type { FipeHistoryPoint, VehiclePageData } from "../types/catalog";
import "./CatalogModelPage.css";

function formatBrl(value: number) {
  return value.toLocaleString("pt-BR", {
    style: "currency",
    currency: "BRL",
  });
}

export default function CatalogModelPage() {
  const { id } = useParams<{ id: string }>();
  const modelId = Number(id);
  const navigate = useNavigate();

  const [data, setData] = useState<VehiclePageData | null>(null);
  const [history, setHistory] = useState<FipeHistoryPoint[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  async function load() {
    if (!modelId || Number.isNaN(modelId)) {
      setError("Modelo inválido.");
      setLoading(false);
      return;
    }

    setLoading(true);
    setError("");
    try {
      // Busca primeiro a pagina do modelo (que atualiza o snapshot FIPE no market-service)
      const pageData = await getCatalogVehiclePage(modelId);
      setData(pageData);

      try {
        const fipeHistory = await getCatalogVehicleFipeHistory(modelId);
        setHistory(fipeHistory);
      } catch {
        setHistory([]);
      }
    } catch {
      setError("Não foi possível carregar os detalhes deste modelo.");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [modelId]);

  if (loading) {
    return (
      <div className="cmp-loading">
        <div className="cmp-spinner" />
        <p>Carregando ficha técnica...</p>
      </div>
    );
  }

  if (error || !data) {
    return (
      <div className="cmp-page">
        <button className="cmp-back" onClick={() => navigate("/catalog")}>
          ← Voltar ao catálogo
        </button>
        <ErrorState
          message={error || "Modelo não encontrado."}
          onRetry={load}
        />
      </div>
    );
  }

  const { vehicle, technicalSpecs, communitySetups } = data;

  return (
    <div className="cmp-page">
      <div className="cmp-top-actions">
        <button className="cmp-back" onClick={() => navigate("/catalog")}>
          ← Voltar ao catálogo
        </button>
        <Link
          to={`/chronic-issues/models/${vehicle.id}`}
          className="cmp-chronic-link"
        >
          ⚠ Ver problemas crônicos →
        </Link>
      </div>

      <section className="cmp-hero">
        <div>
          <span className="cmp-brand">{vehicle.brand}</span>
          <h1>{vehicle.model}</h1>
          <p className="cmp-sub">
            {vehicle.year}
            {vehicle.engineCode ? ` · ${vehicle.engineCode}` : ""}
            {vehicle.aspirationType
              ? ` · ${vehicle.aspirationType.replace(/_/g, " ")}`
              : ""}
          </p>
        </div>

        <div className="cmp-fipe-box">
          <span className="cmp-fipe-label">Tabela FIPE</span>
          <strong className="cmp-fipe-price">
            {data.fipePrice ?? "Indisponível"}
          </strong>
          {data.fipeReferenceMonth && (
            <span className="cmp-fipe-meta">
              Ref.: {data.fipeReferenceMonth}
              {data.fipeCode ? ` · Código ${data.fipeCode}` : ""}
            </span>
          )}
        </div>
      </section>

      <section className="cmp-card">
        <h2>Especificações Técnicas de Fábrica</h2>
        <div className="cmp-specs-grid">
          <div className="cmp-spec">
            <span>Potência</span>
            <strong>
              {technicalSpecs?.factoryHorsepower != null
                ? `${technicalSpecs.factoryHorsepower} hp`
                : "—"}
            </strong>
          </div>
          <div className="cmp-spec">
            <span>Torque</span>
            <strong>
              {technicalSpecs?.factoryTorque != null
                ? `${technicalSpecs.factoryTorque} Nm`
                : "—"}
            </strong>
          </div>
          <div className="cmp-spec">
            <span>Aspiração</span>
            <strong>
              {technicalSpecs?.aspirationType
                ? technicalSpecs.aspirationType.replace(/_/g, " ")
                : "—"}
            </strong>
          </div>
          <div className="cmp-spec">
            <span>Combustível</span>
            <strong>{technicalSpecs?.fuelType ?? "—"}</strong>
          </div>
          <div className="cmp-spec">
            <span>Cilindros</span>
            <strong>{technicalSpecs?.cylinderCount ?? "—"}</strong>
          </div>
          <div className="cmp-spec">
            <span>Velocidade Máxima</span>
            <strong>
              {technicalSpecs?.topSpeed != null
                ? `${technicalSpecs.topSpeed} km/h`
                : "—"}
            </strong>
          </div>
          <div className="cmp-spec">
            <span>Transmissão</span>
            <strong>
              {technicalSpecs?.transmissionType
                ? technicalSpecs.transmissionType.replace(/_/g, " ")
                : "—"}
            </strong>
          </div>
          <div className="cmp-spec">
            <span>Marchas</span>
            <strong>{technicalSpecs?.gearCount ?? "—"}</strong>
          </div>
        </div>
      </section>

      {history.length > 0 && (
        <section className="cmp-card">
          <h2>Histórico de Preço FIPE</h2>
          <div className="cmp-history-list">
            {history.map((point, idx) => (
              <div key={`${point.referenceMonth}-${idx}`} className="cmp-history-row">
                <span>{point.referenceMonth}</span>
                <strong>{formatBrl(point.price)}</strong>
              </div>
            ))}
          </div>
        </section>
      )}

      {communitySetups?.length > 0 && (
        <section className="cmp-card">
          <h2>Setups da Comunidade</h2>
          <div className="cmp-setups-grid">
            {communitySetups.map((setup, idx) => (
              <div key={setup.id ?? idx} className="cmp-setup-item">
                <div className="cmp-setup-head">
                  <span className="cmp-setup-stage">
                    {setup.engineStage?.replace(/_/g, " ") ?? "Setup"}
                  </span>
                  {setup.usage && (
                    <span className="cmp-setup-usage">
                      {setup.usage.replace(/_/g, " ")}
                    </span>
                  )}
                </div>
                <p className="cmp-setup-hp">
                  {setup.targetHorsePower != null
                    ? `${setup.targetHorsePower} hp`
                    : "—"}
                  {setup.targetTorque != null ? ` · ${setup.targetTorque} Nm` : ""}
                </p>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
