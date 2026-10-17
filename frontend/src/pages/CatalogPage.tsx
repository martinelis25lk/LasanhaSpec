import { useEffect, useState } from "react";
import { useParams, Link } from "react-router-dom";
import {
  getCatalogVehicles,
  createCatalogVehicle,
  updateCatalogVehicle,
  deleteCatalogVehicle,
} from "../api/vehicleApi";
import { useCurrentUser } from "../hooks/useCurrentUser";
import type { CatalogVehicle, CatalogVehicleForm } from "../types/catalog";
import CatalogFormModal from "../components/CatalogFormModal/CatalogFormModal";
import { EmptyState, ErrorState } from "../components/StateViews/StateViews";

import "./CatalogPage.css";


export default function CatalogPage() {
  const user = useCurrentUser();
  const isAdmin = user?.role === "ROLE_ADMIN";

  const [vehicles, setVehicles] = useState<CatalogVehicle[]>([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState("");
  const [showForm, setShowForm] = useState(false);
  const [editing, setEditing] = useState<CatalogVehicle | null>(null);
  const [deletingId, setDeletingId] = useState<number | null>(null);
  const [error, setError] = useState("");
  const { brand } = useParams();

    async function load() {
    setLoading(true);
    setError("");
    try {
      setVehicles(await getCatalogVehicles());
    } catch {
      setError("Não foi possível carregar o catálogo.");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, []);

  const normalize = (s: string) =>
    s.normalize("NFD").replace(/[\u0300-\u036f]/g, "").trim().toLowerCase();

  const filtered = vehicles.filter((v) => {
    const term = normalize(search);
    const haystack = normalize(`${v.brand} ${v.model} ${v.year} ${v.engineCode}`);
    const matchesSearch = haystack.includes(term);
    const matchesBrand = brand ? normalize(v.brand) === normalize(brand) : true;
    return matchesSearch && matchesBrand;
  });

  async function handleSubmit(form: CatalogVehicleForm) {
    if (editing) {
      await updateCatalogVehicle(editing.id, form);
    } else {
      await createCatalogVehicle(form);
    }
    setShowForm(false);
    setEditing(null);
    load();
  }

  async function handleDelete(id: number) {
    if (!confirm("Remover este modelo do catálogo? Esta ação não pode ser desfeita.")) return;
    setDeletingId(id);
    try {
      await deleteCatalogVehicle(id);
      load();
    } catch {
      alert("Erro ao remover.");
    } finally {
      setDeletingId(null);
    }
  }

  function openCreate() {
    setEditing(null);
    setShowForm(true);
  }

  function openEdit(v: CatalogVehicle) {
    setEditing(v);
    setShowForm(true);
  }

  return (
    <div className="catalog-page">

      {/* ── Header ──────────────────────────────────────── */}
      <div className="catalog-header">
        <div>
          <h1>Vehicle Catalog</h1>
          <p>Base de modelos de fábrica · {vehicles.length} modelos</p>
        </div>
        {isAdmin && (
          <button className="catalog-add-btn" onClick={openCreate}>
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none"
              stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
              <line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/>
            </svg>
            Add Model
          </button>
        )}
      </div>

      {/* ── Admin banner ─────────────────────────────────── */}
      {isAdmin && (
        <div className="catalog-admin-banner">
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none"
            stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
            <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>
          </svg>
          Você está logado como <strong>Admin</strong> — pode criar, editar e remover modelos do catálogo.
        </div>
      )}

      {/* ── Search ───────────────────────────────────────── */}
      <div className="catalog-search-row">
        <div className="catalog-search-wrap">
          <svg width="15" height="15" viewBox="0 0 24 24" fill="none"
            stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
            <circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/>
          </svg>
          <input
            className="catalog-search"
            placeholder="Buscar marca, modelo, motor ou ano..."
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
        <span className="catalog-count">{filtered.length} resultado{filtered.length !== 1 ? "s" : ""}</span>
      </div>

      {/* ── Grid ─────────────────────────────────────────── */}
    

            {loading ? (
        <div className="catalog-loading">
          <div className="catalog-spinner" />
          <p>Carregando catálogo...</p>
        </div>
      ) : error ? (
        <ErrorState message={error} onRetry={load} />
      ) : vehicles.length === 0 ? (
        <EmptyState
          icon="📚"
          title="O catálogo ainda está vazio"
          description={
            isAdmin
              ? "Cadastre o primeiro modelo para liberar a garagem e os chronic issues."
              : "Os modelos serão adicionados em breve. Volte mais tarde!"
          }
          action={isAdmin ? { label: "Cadastrar primeiro modelo", onClick: openCreate } : undefined}
        />
      ) : filtered.length === 0 ? (
        <p className="catalog-empty">Nenhum modelo encontrado para essa busca.</p>
      ) : (
        <div className="catalog-grid">
          {filtered.map((v) => (
            <div className="model-card-wrap" key={v.id}>
              <Link to={`/catalog/model/${v.id}`} className="model-card">
                <span className="model-brand">{v.brand}</span>
                <h2 className="model-name">{v.model}</h2>
                <p className="model-sub">{v.year} · {v.engineCode}</p>

                <div className="model-badges">
                  {v.aspirationType && (
                    <span className={`model-badge asp-${v.aspirationType.toLowerCase()}`}>
                      {v.aspirationType.replace("_", " ")}
                    </span>
                  )}
                  {v.driveType && (
                    <span className={`model-badge drive-${v.driveType.toLowerCase()}`}>
                      {v.driveType}
                    </span>
                  )}
                </div>

                <div className="model-stats">
                  <div><span>{v.factoryHorsepower ?? "—"}</span><small>hp</small></div>
                  <div><span>{v.factoryTorque ?? "—"}</span><small>Nm</small></div>
                  <div><span>{v.factoryWeight ?? "—"}</span><small>kg</small></div>
                </div>
              </Link>

              {isAdmin && (
                <div className="model-card-actions">
                  <button
                    className="catalog-btn-edit"
                    onClick={() => openEdit(v)}
                    title="Editar"
                  >
                    <svg width="13" height="13" viewBox="0 0 24 24" fill="none"
                      stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                      <path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7"/>
                      <path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z"/>
                    </svg>
                  </button>
                  <button
                    className="catalog-btn-delete"
                    onClick={() => handleDelete(v.id)}
                    disabled={deletingId === v.id}
                    title="Remover"
                  >
                    {deletingId === v.id ? "..." : (
                      <svg width="13" height="13" viewBox="0 0 24 24" fill="none"
                        stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                        <polyline points="3 6 5 6 21 6"/>
                        <path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/>
                        <path d="M10 11v6M14 11v6"/>
                      </svg>
                    )}
                  </button>
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      {/* ── Modal de formulário ───────────────────────────── */}
      {showForm && (
        <CatalogFormModal
          editing={editing}
          onClose={() => { setShowForm(false); setEditing(null); }}
          onSubmit={handleSubmit}
        />
      )}
    </div>
  );
}