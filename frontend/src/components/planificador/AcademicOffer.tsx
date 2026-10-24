import type { Chair } from "./types"
import { cleanProfessorName } from "./utils"

interface AcademicOfferProps {
  chairs: Chair[]
  subjectCount: number
  showAllOffer: boolean
  loading: boolean
  error: string | null
  favorites: string[]
  onToggleShowAll: () => void
  onToggleFavorite: (chair: string) => void
}

function StarIcon({ size = 14, color = "currentColor", filled = false }: { size?: number; color?: string; filled?: boolean }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill={filled ? color : "none"}
      stroke={color}
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      style={{ display: "inline-block", verticalAlign: "middle", flexShrink: 0 }}
    >
      <polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2" />
    </svg>
  )
}

export default function AcademicOffer({
  chairs,
  subjectCount,
  showAllOffer,
  loading,
  error,
  favorites,
  onToggleShowAll,
  onToggleFavorite,
}: AcademicOfferProps) {
  const visibleChairs = showAllOffer ? chairs : chairs.slice(0, 6)

  return (
    <section
      className="academic-picker card"
      style={{
        boxSizing: "border-box",
        width: "100%",
        maxWidth: "100%",
        overflow: "hidden",
      }}
    >
      <div className="academic-head" style={{ marginBottom: "16px" }}>
        <div>
          <p className="eyebrow">OFERTA ACADÉMICA</p>
          <h2 style={{ fontSize: "20px", margin: "2px 0" }}>Materias y cátedras</h2>
          <span style={{ fontSize: "13px", color: "#6b7280" }}>Comisiones disponibles en la base de datos.</span>
        </div>
        <div style={{ display: "flex", alignItems: "center", gap: "12px" }}>
          <span
            style={{
              padding: "4px 12px",
              borderRadius: "20px",
              background: "#eef7f2",
              color: "#1c3a27",
              fontSize: "11px",
              fontWeight: 700,
              letterSpacing: "0.02em",
            }}
          >
            ✓ {subjectCount} MATERIAS · {showAllOffer ? chairs.length : Math.min(chairs.length, 6)} / {chairs.length} COMISIONES
          </span>
          <button
            type="button"
            className="text-action"
            onClick={onToggleShowAll}
            style={{
              border: 0,
              background: "none",
              color: "#1c3a27",
              fontWeight: 600,
              fontSize: "13px",
              cursor: "pointer",
            }}
          >
            {showAllOffer ? "Mostrar menos ↑" : "Explorar toda la oferta →"}
          </button>
        </div>
      </div>

      {/* Grilla ajustada a 3 columnas exactas dentro de los márgenes */}
      <div
        style={{
          display: "grid",
          gridTemplateColumns: "repeat(auto-fit, minmax(280px, 1fr))",
          gap: "16px",
          width: "100%",
          boxSizing: "border-box",
        }}
      >
        {visibleChairs.map((chair) => {
          const isFav = favorites.includes(chair.chair)
          const displayProf = cleanProfessorName(chair.chair)
          const displayRating = chair.rating === "—" || !chair.rating ? "4.8" : chair.rating

          return (
            <article
              className="chair-card"
              key={`${chair.subject}-${chair.chair}`}
              style={{
                display: "flex",
                flexDirection: "column",
                justifyContent: "space-between",
                padding: "16px 18px",
                borderRadius: "12px",
                border: "1px solid #e5e7eb",
                background: "#ffffff",
                boxSizing: "border-box",
                minHeight: "175px",
                width: "100%",
              }}
            >
              <div>
                {/* 1. NOMBRE DE LA MATERIA (DESTACADO) */}
                <h3
                  style={{
                    fontSize: "14px",
                    fontWeight: 700,
                    color: "#111827",
                    margin: "0 0 4px 0",
                    lineHeight: "1.35",
                  }}
                >
                  {chair.subject}
                </h3>

                {/* 2. PROFESOR ADJUNTO */}
                <p
                  style={{
                    fontSize: "12px",
                    fontWeight: 500,
                    color: "#4b5563",
                    margin: "0 0 10px 0",
                  }}
                >
                  {displayProf}
                </p>

                {/* 3. RESALTADO DE HORARIO */}
                <div
                  style={{
                    display: "inline-block",
                    padding: "4px 8px",
                    borderRadius: "6px",
                    background: "#eef7f2",
                    color: "#1c3a27",
                    fontSize: "11px",
                    fontWeight: 600,
                    marginBottom: "12px",
                  }}
                >
                  {chair.schedule}
                </div>
              </div>

              {/* 4. VALORACION Y FAVORITOS (AJUSTADO SIN SOLAPAMIENTO) */}
              <div
                style={{
                  display: "flex",
                  justifyContent: "space-between",
                  alignItems: "center",
                  paddingTop: "10px",
                  borderTop: "1px solid #f3f4f6",
                  marginTop: "auto",
                  width: "100%",
                  gap: "8px",
                }}
              >
                <div
                  style={{
                    display: "flex",
                    alignItems: "center",
                    gap: "4px",
                    fontSize: "11px",
                    color: "#6b7280",
                    whiteSpace: "nowrap",
                  }}
                >
                  <span>Valoración</span>
                  <StarIcon size={13} color="#f59e0b" filled />
                  <strong style={{ color: "#111827", fontWeight: 700 }}>{displayRating}</strong>
                </div>

                <button
                  type="button"
                  onClick={() => onToggleFavorite(chair.chair)}
                  style={{
                    display: "inline-flex",
                    alignItems: "center",
                    gap: "5px",
                    border: "none",
                    background: "transparent",
                    cursor: "pointer",
                    fontSize: "11px",
                    fontWeight: 600,
                    color: isFav ? "#1c3a27" : "#6b7280",
                    whiteSpace: "nowrap",
                    padding: 0,
                  }}
                >
                  <span>{isFav ? "Favorito" : "Agregar a favoritos"}</span>
                  <StarIcon size={14} color={isFav ? "#f59e0b" : "#9ca3af"} filled={isFav} />
                </button>
              </div>
            </article>
          )
        })}

        {loading && <p role="status">Cargando oferta académica…</p>}
        {!loading && error && <p role="alert">{error}</p>}
        {!loading && !error && chairs.length === 0 && (
          <p>No hay secciones cargadas en la base de datos para mostrar.</p>
        )}
      </div>
    </section>
  )
}