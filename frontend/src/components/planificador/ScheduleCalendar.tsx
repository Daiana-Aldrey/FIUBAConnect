import { Icon } from "../../components/Icons"
import { CALENDAR_DAYS, CALENDAR_ROW_HEIGHT, CALENDAR_TIME_SLOTS, PLAN_TYPE_OPTIONS } from "./constants"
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
  blockedDayCount,
  timeRestrictionCount,
}: ScheduleCalendarProps) {
  const activePlan = plans[option]

  return (
    <>
      <div className="generator-head" style={{ marginTop: "28px", marginBottom: "16px" }}>
        <div>
          <p className="eyebrow">GENERADOR DE ALTERNATIVAS</p>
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
              {targetSubjectsCount} materias · {blockedDayCount} días · {timeRestrictionCount} franjas
            </span>
          </div>
        </button>
      </div>

      {plans.length > 0 ? (
        <div className="plan-cards">
          {plans.map((plan, index) => (
            <button
              key={plan.name}
              className={`plan-card ${option === index ? "selected" : ""}`}
              onClick={() => onSelectOption(index)}
              style={{
                padding: "16px 18px",
                borderRadius: "12px",
                border: option === index ? "2px solid #1c3a27" : "1px solid #d1d5db",
                background: option === index ? "#f8faf9" : "#ffffff",
              }}
            >
              <span className="radio"><i /></span>
              <div style={{ width: "100%" }}>
                <div className="plan-card-title">
                  <strong style={{ fontSize: "15px", color: "#111827" }}>{plan.name}</strong>
                  <Badge tone={index === 0 ? "green" : "neutral"}>{plan.label}</Badge>
                </div>

                <p style={{ fontSize: "12.5px", color: "#374151", fontWeight: 500, margin: "4px 0 12px 0" }}>
                  {plan.description}
                </p>

                <div className="plan-metrics" style={{ display: "flex", gap: "20px", marginTop: "8px" }}>
                  <span>
                    <small style={{ display: "block", fontSize: "10px", color: "#4b5563", fontWeight: 700, letterSpacing: "0.04em" }}>
                      CARGA SEMANAL
                    </small>
                    <b style={{ fontSize: "13px", color: "#111827", fontWeight: 700 }}>{plan.hours}</b>
                  </span>
                  <span>
                    <small style={{ display: "block", fontSize: "10px", color: "#4b5563", fontWeight: 700, letterSpacing: "0.04em" }}>
                      CURSADA
                    </small>
                    <b style={{ fontSize: "13px", color: "#111827", fontWeight: 700 }}>{plan.days}</b>
                  </span>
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
        </div>

        <div className="calendar-grid">
          <div className="corner" />
          {CALENDAR_DAYS.map((day) => (
            <div className="day-head" key={day}>
              {day}
            </div>
          ))}
          {CALENDAR_TIME_SLOTS.map((time, row) => (
            <div className="calendar-row" key={time}>
              {/* HORARIOS IZQUIERDA: OSCUROS Y LEGIBLES */}
              <div className="time-cell" style={{ color: "#111827", fontWeight: 700, fontSize: "12.5px" }}>
                {time}
              </div>
              {CALENDAR_DAYS.map((day, col) => (
                <div className="calendar-cell" key={day}>
                  {scheduleSets[option]
                    ?.filter((block) => block.row === row && block.col === col)
                    .map((block, index) => {
                      const formattedDetail = formatBlockDetail(block.detail)
                      const [rawStart = "08:00", rawEnd = "10:00"] = block.time.split(/[–-]/)
                      const startMins = timeToMinutes(block.startTime || rawStart)
                      const endMins = timeToMinutes(block.endTime || rawEnd)
                      const durationMins = Math.max(60, endMins - startMins)
                      const minuteOffsetInRow = startMins % 60
                      const topPx = (minuteOffsetInRow / 60) * CALENDAR_ROW_HEIGHT + 2
                      const heightPx = (durationMins / 60) * CALENDAR_ROW_HEIGHT - 4

                      return (
                        <div
                          className={`class-block ${block.color}`}
                          key={`${block.name}-${block.time}-${col}-${index}`}
                          style={{
                            top: `${topPx}px`,
                            height: `${heightPx}px`,
                          }}
                        >
                          <strong>{block.name}</strong>
                          <span style={{ color: "#374151", fontWeight: 600, fontSize: "11px", display: "block", marginTop: "2px" }}>
                            {formattedDetail}
                          </span>
                          {/* FRANJA DE HORARIO DENTRO DEL BLOQUE */}
                          <small style={{ color: "#111827", fontWeight: 700, fontSize: "11.5px", display: "block", marginTop: "4px" }}>
                            {block.time}
                          </small>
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