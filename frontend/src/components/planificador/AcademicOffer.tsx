import { useState, type CSSProperties } from "react"
import type { Chair } from "./types"
import { cleanProfessorName, dayToCol, formatTimeStr, getSubjectColor, minutesToTime, timeToMinutes } from "./utils"

interface AcademicOfferProps {
  chairs: Chair[]
  subjectCount: number
  showAllOffer: boolean
  loading: boolean
  error: string | null
  favorites: string[]
  onToggleShowAll: () => void
  onToggleFavorite: (chair: Chair) => void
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

const COLOR_ACCENTS: Record<string, { border: string; bg: string; text: string; headerBg: string }> = {
  purple: { border: "#7c3aed", bg: "#f3eefc", text: "#6b21a8", headerBg: "#3b0764" },
  green:  { border: "#16a34a", bg: "#eef7f2", text: "#1c3a27", headerBg: "#1c3a27" },
  blue:   { border: "#2563eb", bg: "#eff6ff", text: "#1d4ed8", headerBg: "#1e3a8a" },
  orange: { border: "#ea580c", bg: "#fff7ed", text: "#c2410c", headerBg: "#7c2d12" },
  teal:   { border: "#0d9488", bg: "#f0fdf4", text: "#0f766e", headerBg: "#134e4a" },
  rose:   { border: "#e11d48", bg: "#fff1f2", text: "#be123c", headerBg: "#881337" },
}

const DAY_LABELS: Record<string, string> = {
  MONDAY: "Lunes", LUNES: "Lunes", LUN: "Lunes",
  TUESDAY: "Martes", MARTES: "Martes", MAR: "Martes",
  WEDNESDAY: "Miércoles", MIERCOLES: "Miércoles", MIÉ: "Miércoles", MIE: "Miércoles",
  THURSDAY: "Jueves", JUEVES: "Jueves", JUE: "Jueves",
  FRIDAY: "Viernes", VIERNES: "Viernes", VIE: "Viernes",
  SATURDAY: "Sábado", SÁBADO: "Sábado", SABADO: "Sábado", SAB: "Sábado",
}

interface ScheduleLineItem {
  label: string
  day: string
  col: number
  startMins: number
  endMins: number
}

function sortAndMergeScheduleItems(items: ScheduleLineItem[]) {
  const sorted = [...items].sort((a, b) => {
    if (a.col !== b.col) return a.col - b.col
    if (a.startMins !== b.startMins) return a.startMins - b.startMins
    return a.endMins - b.endMins
  })

  const merged: ScheduleLineItem[] = []
  for (const item of sorted) {
    const prev = merged[merged.length - 1]
    if (prev && prev.col === item.col && prev.label === item.label && prev.endMins >= item.startMins) {
      prev.endMins = Math.max(prev.endMins, item.endMins)
    } else {
      merged.push({ ...item })
    }
  }

  return merged.map((item) => ({
    label: item.label,
    detail: `${item.day} ${minutesToTime(item.startMins)}–${minutesToTime(item.endMins)}`,
  }))
}

function formatScheduleLines(chair: Chair) {
  if (chair.schedules && chair.schedules.length > 0) {
    if (chair.schedules.length === 1) {
      const s = chair.schedules[0]
      const day = DAY_LABELS[s.day.toUpperCase()] || s.day
      const start = formatTimeStr(s.startTime)
      const end = formatTimeStr(s.endTime)
      return [
        {
          label: "Teórico-Práctico",
          detail: `${day} ${start}–${end}`,
        },
      ]
    }
    const items: ScheduleLineItem[] = chair.schedules.map((s, idx) => {
      const day = DAY_LABELS[s.day.toUpperCase()] || s.day
      const start = formatTimeStr(s.startTime)
      const end = formatTimeStr(s.endTime)
      return {
        label: idx === 0 ? "Teórica" : "Práctica",
        day,
        col: dayToCol(s.day),
        startMins: timeToMinutes(start),
        endMins: timeToMinutes(end),
      }
    })
    return sortAndMergeScheduleItems(items)
  }

  if (!chair.schedule) return [{ label: "Teórico-Práctico", detail: "Sin horario" }]

  const cleanSchedule = chair.schedule.replace(/::+/g, ":")
  const parts = cleanSchedule.split("·").map((p) => p.trim())
  if (parts.length <= 1) {
    return [{ label: "Teórico-Práctico", detail: cleanSchedule }]
  }

  const parsedItems: ScheduleLineItem[] = []
  for (let idx = 0; idx < parts.length; idx++) {
    const part = parts[idx].replace(/::+/g, ":")
    const match = part.match(/^(\S+)\s+(\d{1,2}:\d{2})\s*[–-]\s*(\d{1,2}:\d{2})$/)
    if (!match) {
      return parts.map((p, i) => ({
        label: i === 0 ? "Teórica" : "Práctica",
        detail: p.replace(/::+/g, ":"),
      }))
    }
    const rawDay = match[1]
    const day = DAY_LABELS[rawDay.toUpperCase()] || rawDay
    const start = formatTimeStr(match[2])
    const end = formatTimeStr(match[3])
    parsedItems.push({
      label: idx === 0 ? "Teórica" : "Práctica",
      day,
      col: dayToCol(rawDay),
      startMins: timeToMinutes(start),
      endMins: timeToMinutes(end),
    })
  }

  return sortAndMergeScheduleItems(parsedItems)
}

function subjectAccent(chair: Chair) {
  const colorKey = getSubjectColor(chair.subject, chair.subjectCode, chair.colorCode)
  return COLOR_ACCENTS[colorKey] || COLOR_ACCENTS.green
}

// Cantidad de materias visibles antes de "Explorar toda la oferta"
const PREVIEW_SUBJECTS = 6

interface ChairCardProps {
  chair: Chair
  isFav: boolean
  onToggleFavorite: (chair: Chair) => void
}

function ChairCard({ chair, isFav, onToggleFavorite }: ChairCardProps) {
  const displayProf = cleanProfessorName(chair.chair)
  const displayRating = chair.rating === "—" || !chair.rating ? "4.8" : chair.rating

  const accent = subjectAccent(chair)
  const scheduleLines = formatScheduleLines(chair)

  return (
    <article
      className="chair-card"
      style={{
        padding: 0,
        borderLeft: `5px solid ${accent.border}`,
        overflow: "hidden",
        display: "flex",
        flexDirection: "column",
        justifyContent: "space-between",
        borderRadius: "12px",
        borderTop: "1px solid #d1d5db",
        borderRight: "1px solid #d1d5db",
        borderBottom: "1px solid #d1d5db",
      }}
    >
      <div>
        {/* ENCABEZADO SIN ESPACIOS EN BLANCO */}
        <div
          style={{
            background: accent.headerBg,
            color: "#ffffff",
            padding: "10px 14px",
            display: "flex",
            justifyContent: "space-between",
            alignItems: "center",
          }}
        >
          <h3 style={{ fontSize: "14px", fontWeight: 700, margin: 0, color: "#ffffff", lineHeight: "1.2" }}>
            {chair.subject}
          </h3>
          <span style={{ fontSize: "11px", fontWeight: 600, color: "#ffffff", opacity: 0.9, whiteSpace: "nowrap" }}>
            Curso: {chair.sectionCode}
          </span>
        </div>

        {/* CONTENIDO INTERNO */}
        <div style={{ padding: "12px 14px 0 14px" }}>
          <p className="chair-prof" style={{ margin: "0 0 10px 0", fontWeight: 600, color: "#374151", fontSize: "13px" }}>
            {displayProf}
          </p>

          {/* ETIQUETAS CON COLOR DE LETRA UNIFORME Y NEGRO */}
          <div style={{ display: "flex", flexDirection: "column", gap: "5px", marginBottom: "12px" }}>
            {scheduleLines.map((line, idx) => (
              <div
                key={idx}
                style={{
                  padding: "5px 10px",
                  borderRadius: "6px",
                  background: accent.bg,
                  fontSize: "11.5px",
                  fontWeight: 500,
                  color: "#374151",
                }}
              >
                <strong style={{ color: "#111827", fontWeight: 700 }}>{line.label}: </strong>
                <span>{line.detail}</span>
              </div>
            ))}
          </div>
        </div>
      </div>

      <div className="chair-footer" style={{ padding: "10px 14px 12px 14px", borderTop: "1px solid #e5e7eb" }}>
        <div className="chair-rating-info">
          <span>Valoración</span>
          <StarIcon size={13} color="#f59e0b" filled />
          <strong>{displayRating}</strong>
        </div>

        <button
          type="button"
          className={`chair-fav-btn ${isFav ? "active" : ""}`}
          onClick={() => onToggleFavorite(chair)}
        >
          <span>{isFav ? "Favorito" : "Agregar a favoritos"}</span>
          <StarIcon size={14} color={isFav ? "#1c3a27" : "#9ca3af"} filled={isFav} />
        </button>
      </div>
    </article>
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
  const [openSubjects, setOpenSubjects] = useState<Set<string>>(new Set())

  // Una solapa por materia, en el mismo orden en que llegan las comisiones
  const chairsBySubject = new Map<string, Chair[]>()
  for (const chair of chairs) {
    const group = chairsBySubject.get(chair.subjectCode)
    if (group) {
      group.push(chair)
    } else {
      chairsBySubject.set(chair.subjectCode, [chair])
    }
  }
  const subjects = [...chairsBySubject]
  const visibleSubjects = showAllOffer ? subjects : subjects.slice(0, PREVIEW_SUBJECTS)

  const toggleSubject = (code: string) =>
    setOpenSubjects((current) => {
      const next = new Set(current)
      if (next.has(code)) {
        next.delete(code)
      } else {
        next.add(code)
      }
      return next
    })

  return (
    <section className="academic-picker card">
      <div className="academic-head">
        <div>
          <p className="eyebrow">OFERTA ACADÉMICA</p>
          <h2>Materias y cátedras</h2>
          <span>Comisiones disponibles en la base de datos.</span>
        </div>
        <div>
          <span className="offer-count-pill">
            ✓ {subjectCount} MATERIAS · {chairs.length} COMISIONES
          </span>
          {subjects.length > PREVIEW_SUBJECTS && (
            <button
              type="button"
              className="text-action"
              onClick={onToggleShowAll}
              style={{ display: "inline-flex", alignItems: "center", gap: "6px" }}
            >
              {showAllOffer ? (
                "Mostrar menos ↑"
              ) : (
                <>
                  <span>Explorar toda la oferta</span>
                  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
                    <line x1="5" y1="12" x2="19" y2="12" />
                    <polyline points="12 5 19 12 12 19" />
                  </svg>
                </>
              )}
            </button>
          )}
        </div>
      </div>

      <div className="subject-tabs">
        {visibleSubjects.map(([code, subjectChairs]) => {
          const accent = subjectAccent(subjectChairs[0])
          const open = openSubjects.has(code)
          const favoriteCount = subjectChairs.filter((chair) => favorites.includes(chair.id)).length

          return (
            <section
              key={code}
              className="subject-tab"
              style={{ "--subject-border": accent.border, "--subject-bg": accent.bg, "--subject-text": accent.text } as CSSProperties}
            >
              <button
                type="button"
                className="subject-tab-header"
                aria-expanded={open}
                onClick={() => toggleSubject(code)}
              >
                <span className="subject-tab-caret" aria-hidden="true">▶</span>
                <span className="subject-tab-name">{subjectChairs[0].subject}</span>
                {favoriteCount > 0 && (
                  <span className="subject-tab-favorites">
                    <StarIcon size={12} color="#f59e0b" filled /> {favoriteCount}
                  </span>
                )}
                <span className="subject-tab-count">
                  {subjectChairs.length} {subjectChairs.length === 1 ? "cátedra" : "cátedras"}
                </span>
              </button>

              {open && (
                <div className="chair-grid subject-tab-body">
                  {subjectChairs.map((chair) => (
                    <ChairCard
                      key={chair.id}
                      chair={chair}
                      isFav={favorites.includes(chair.id)}
                      onToggleFavorite={onToggleFavorite}
                    />
                  ))}
                </div>
              )}
            </section>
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
