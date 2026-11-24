import { useState, type CSSProperties } from "react"
import { Icon } from "../../components/Icons"
import { CALENDAR_DAYS, CALENDAR_ROW_HEIGHT, CALENDAR_START_HOUR, CALENDAR_TIME_SLOTS, PLAN_TYPE_OPTIONS } from "./constants"
import type { PlanMetric, ScheduleBlock, PlanType } from "./types"
import { formatBlockDetail, timeToMinutes } from "./utils"

interface ScheduleCalendarProps {
  plans: PlanMetric[]
  totalOptionsFound: number
  scheduleSets: ScheduleBlock[][]
  option: number
  loading: boolean
  selectedPlanType: PlanType
  onSelectOption: (option: number) => void
  onSelectPlanType: (planType: PlanType) => void
  onOpenRestrictions: () => void
  targetSubjectsCount: number
  requiredSubjectsCount: number
  blockedDayCount: number
  timeRestrictionCount: number
}

function Badge({ children, tone = "neutral" }: { children: React.ReactNode; tone?: string }) {
  return <span className={`badge badge-${tone}`}>{children}</span>
}

export default function ScheduleCalendar({
  plans,
  totalOptionsFound: _totalOptionsFound,
  scheduleSets,
  option,
  loading,
  selectedPlanType,
  onSelectOption,
  onSelectPlanType,
  onOpenRestrictions,
  targetSubjectsCount,
  requiredSubjectsCount,
  blockedDayCount,
  timeRestrictionCount,
}: ScheduleCalendarProps) {
  const activePlan = plans[option]
  const [showFullDay, setShowFullDay] = useState(false)
  const blocks = scheduleSets[option] ?? []

  // Rango visible: de la primera a la última hora con clases del plan activo
  const LAST_ROW = CALENDAR_TIME_SLOTS.length
  let firstRow = 0
  let lastRow = LAST_ROW
  if (!showFullDay && blocks.length > 0) {
    const starts = blocks.map((block) => timeToMinutes(block.startTime || block.time.split(/[–-]/)[0]))
    const ends = blocks.map((block) => timeToMinutes(block.endTime || block.time.split(/[–-]/)[1] || "00:00"))
    firstRow = Math.max(0, Math.floor(Math.min(...starts) / 60) - CALENDAR_START_HOUR)
    lastRow = Math.min(LAST_ROW, Math.max(firstRow + 1, Math.ceil(Math.max(...ends) / 60) - CALENDAR_START_HOUR))
  } else if (!showFullDay) {
    // Sin plan: una grilla corta de referencia en lugar de las 17 filas vacías
    firstRow = 8 - CALENDAR_START_HOUR
    lastRow = 13 - CALENDAR_START_HOUR
  }
  const visibleSlots = CALENDAR_TIME_SLOTS.map((time, row) => ({ time, row })).slice(firstRow, lastRow)
  const isCompactRange = visibleSlots.length < CALENDAR_TIME_SLOTS.length

  // El sábado solo aparece si el plan tiene clases ese día
  const saturdayCol = CALENDAR_DAYS.length - 1
  const visibleDays = CALENDAR_DAYS
    .map((day, col) => ({ day, col }))
    .filter(({ col }) => showFullDay || col !== saturdayCol || blocks.some((block) => block.col === saturdayCol))

  return (
    <>
      <div className="generator-head" style={{ marginTop: "8px", marginBottom: "16px" }}>
        <div>
          <h2>Elegí el enfoque de tu cursada</h2>
          <div role="group" aria-label="Tipo de plan" className="plan-type-selector">
            {PLAN_TYPE_OPTIONS.map(({ type, label, description }) => (
              <button
                key={type}
                type="button"
                aria-pressed={selectedPlanType === type}
                aria-label={`${label}: ${description}`}
                title={description}
                className={`plan-type-btn ${selectedPlanType === type ? "active" : ""}`}
                onClick={() => onSelectPlanType(type)}
              >
                {label}
              </button>
            ))}
          </div>
        </div>

        {/* BOTÓN MIS RESTRICCIONES */}
        <button
          type="button"
          onClick={onOpenRestrictions}
          style={{
            display: "inline-flex",
            alignItems: "center",
            gap: "12px",
            padding: "10px 18px",
            borderRadius: "10px",
            border: "1px solid #d1d5db",
            background: "#ffffff",
            cursor: "pointer",
            boxShadow: "0 1px 3px rgba(0,0,0,0.05)",
            transition: "all 0.15s ease",
          }}
        >
          <div
            style={{
              display: "grid",
              placeItems: "center",
              width: "32px",
              height: "32px",
              borderRadius: "8px",
              background: "#1c3a27",
              color: "#ffffff",
              flexShrink: 0,
            }}
          >
            <Icon name="filter" size={16} />
          </div>
          <div style={{ textAlign: "left" }}>
            <strong style={{ display: "block", fontSize: "14px", color: "#111827", fontWeight: 700, lineHeight: "1.2" }}>
              Mis restricciones
            </strong>
            <span style={{ fontSize: "12px", color: "#374151", fontWeight: 600 }}>
              {targetSubjectsCount} materias{requiredSubjectsCount > 0 ? ` (${requiredSubjectsCount} fijas)` : ""} · {blockedDayCount} días · {timeRestrictionCount} franjas
            </span>
          </div>
        </button>
      </div>

      {plans.length > 0 ? (
        <div className="plan-cards" role="radiogroup" aria-label="Alternativas generadas">
          {plans.map((plan, index) => (
            <button
              key={plan.name}
              type="button"
              role="radio"
              aria-checked={option === index}
              className={`plan-card ${option === index ? "selected" : ""}`}
              onClick={() => onSelectOption(index)}
              title={plan.description}
            >
              <span className="radio"><i /></span>
              <div className="plan-card-content">
                <div className="plan-card-title">
                  <strong>{plan.name}</strong>
                  <Badge tone={index === 0 ? "green" : "neutral"}>{plan.label}</Badge>
                </div>
                <div className="plan-metrics">
                  <span><small>Carga</small><b>{plan.hours}</b></span>
                  <span><small>Cursada</small><b>{plan.days}</b></span>
                </div>
              </div>
            </button>
          ))}
        </div>
      ) : loading ? (
        <div className="plan-cards">
          <p role="status" style={{ margin: 0, padding: "16px 18px", fontSize: "14px", color: "var(--muted)" }}>
            Calculando opciones…
          </p>
        </div>
      ) : (
        <p className="inline-error-message" role="alert" style={{ marginBottom: "20px" }}>
          {targetSubjectsCount === 0
            ? "Configurá la cantidad de materias en «Mis restricciones» para generar alternativas."
            : "No hay planes disponibles para la oferta y restricciones actuales."}
        </p>
      )}

      <section className="calendar card">
        <div className="calendar-top">
          <p style={{ margin: 0, display: "flex", alignItems: "center", gap: "6px" }}>
            <span className="drag-dot" />{" "}
            <strong style={{ color: "#111827", fontWeight: 700, fontSize: "13px" }}>
              {loading ? "Calculando opciones..." : `Mostrando: ${activePlan?.name || "Sin planes"}`}
            </strong>
          </p>
          {blocks.length > 0 && (
            <button
              type="button"
              className="text-action calendar-range-toggle"
              aria-pressed={showFullDay}
              onClick={() => setShowFullDay((current) => !current)}
            >
              {showFullDay
                ? "Ajustar a mis horarios"
                : isCompactRange
                  ? `${visibleSlots[0]?.time}–${CALENDAR_START_HOUR + lastRow}:00 · Ver día completo`
                  : "Ver día completo"}
            </button>
          )}
        </div>

        <div
          className="calendar-grid"
          style={{ "--calendar-days": visibleDays.length, "--calendar-row-height": `${CALENDAR_ROW_HEIGHT}px` } as CSSProperties}
        >
          <div className="corner" />
          {visibleDays.map(({ day }) => (
            <div className="day-head" key={day}>
              {day}
            </div>
          ))}
          {visibleSlots.map(({ time, row }) => (
            <div className="calendar-row" key={time}>
              <div className="time-cell">{time}</div>
              {visibleDays.map(({ day, col }) => (
                <div className="calendar-cell" key={day}>
                  {blocks
                    .filter((block) => block.row === row && block.col === col)
                    .map((block, index) => {
                      const formattedDetail = formatBlockDetail(block.detail)
                      const [rawStart = "08:00", rawEnd = "10:00"] = block.time.split(/[–-]/)
                      const startMins = timeToMinutes(block.startTime || rawStart)
                      const endMins = timeToMinutes(block.endTime || rawEnd)
                      const durationMins = Math.max(60, endMins - startMins)
                      const minuteOffsetInRow = startMins % 60
                      const topPx = (minuteOffsetInRow / 60) * CALENDAR_ROW_HEIGHT + 2
                      const heightPx = (durationMins / 60) * CALENDAR_ROW_HEIGHT - 4
                      const isShort = durationMins < 120

                      return (
                        <div
                          className={`class-block ${block.color} ${isShort ? "short" : ""}`}
                          key={`${block.name}-${block.time}-${col}-${index}`}
                          title={`${block.name} · ${formattedDetail} · ${block.time}`}
                          style={{
                            top: `${topPx}px`,
                            height: `${heightPx}px`,
                          }}
                        >
                          <strong>{block.name}</strong>
                          {!isShort && <span className="class-block-detail">{formattedDetail}</span>}
                          <small>{block.time}</small>
                        </div>
                      )
                    })}
                </div>
              ))}
            </div>
          ))}
        </div>
      </section>
    </>
  )
}