import { Icon } from "../../components/Icons"
import { CALENDAR_DAYS, PLAN_TYPE_OPTIONS } from "./constants"
import type { PlanMetric, ScheduleBlock, PlanType } from "./types"

interface ScheduleCalendarProps {
  plans: PlanMetric[]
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
  modality: string
}

function Badge({ children, tone = "neutral" }: { children: React.ReactNode; tone?: string }) {
  return <span className={`badge badge-${tone}`}>{children}</span>
}

export default function ScheduleCalendar({
  plans,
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
  modality,
}: ScheduleCalendarProps) {
  const activePlan = plans[option]

  return (
    <>
      <div className="generator-head">
        <div>
          <p className="eyebrow">GENERADOR DE ALTERNATIVAS</p>
          <h2>Elegí el enfoque de tu cursada</h2>
          <div
            role="group"
            aria-label="Tipo de plan"
            style={{ display: "inline-flex", gap: "4px", padding: "4px", marginTop: "12px", border: "1px solid #d1d5db", borderRadius: "8px", background: "#ffffff" }}
          >
            {PLAN_TYPE_OPTIONS.map(({ type, label, description }) => (
              <button
                key={type}
                type="button"
                aria-pressed={selectedPlanType === type}
                aria-label={`${label}: ${description}`}
                title={description}
                onClick={() => onSelectPlanType(type)}
                style={{
                  minHeight: "36px",
                  padding: "0 12px",
                  border: 0,
                  borderRadius: "6px",
                  background: selectedPlanType === type ? "#1c3a27" : "transparent",
                  color: selectedPlanType === type ? "#ffffff" : "#374151",
                  fontSize: "12px",
                  fontWeight: 600,
                  cursor: "pointer",
                }}
              >
                {label}
              </button>
            ))}
          </div>
        </div>
        <button className="preferences compact" onClick={onOpenRestrictions}>
          <Icon name="filter" />
          <div>
            <strong>Mis restricciones</strong>
            <span>
              {targetSubjectsCount} materias · {blockedDayCount} días · {timeRestrictionCount} franjas · {modality}
            </span>
          </div>
          <Icon name="chevron" size={16} />
        </button>
      </div>

      <div className="plan-cards">
        {plans.map((plan, index) => (
          <button
            key={plan.name}
            className={`plan-card ${option === index ? "selected" : ""}`}
            onClick={() => onSelectOption(index)}
          >
            <span className="radio"><i /></span>
            <div>
              <div className="plan-card-title">
                <strong>{plan.name}</strong>
                <Badge tone={index === 0 ? "green" : "neutral"}>{plan.label}</Badge>
              </div>
              <p>{plan.description}</p>
              <div className="plan-metrics">
                <span><small>CARGA SEMANAL</small><b>{plan.hours}</b></span>
                <span><small>CURSADA</small><b>{plan.days}</b></span>
              </div>
            </div>
          </button>
        ))}
        {plans.length === 0 && (
          <p role="status">
            {loading ? "Calculando opciones…" : "No hay planes disponibles para la oferta y restricciones actuales."}
          </p>
        )}
      </div>

      <section className="calendar card">
        <div className="calendar-top">
          <div>
            <button>‹</button>
            <strong>16–20 de marzo</strong>
            <button>›</button>
          </div>
          <p>
            <span className="drag-dot" />{" "}
            {loading ? "Calculando opciones..." : `Mostrando: ${activePlan?.name || "Sin planes"}`}
          </p>
        </div>
        <div className="calendar-grid">
          <div className="corner" />
          {CALENDAR_DAYS.map((day) => (
            <div className={`day-head ${day.includes("18") ? "today" : ""}`} key={day}>{day}</div>
          ))}
          {["14:00", "16:00", "18:00", "20:00", "22:00"].map((time, row) => (
            <div className="calendar-row" key={time}>
              <div className="time-cell">{time}</div>
              {CALENDAR_DAYS.map((day, col) => (
                <div className="calendar-cell" key={day}>
                  {scheduleSets[option]
                    ?.filter((block) => block.row === row && block.col === col)
                    .map((block, index) => (
                      <div
                        className={`class-block ${block.color}`}
                        key={`${block.name}-${block.time}-${col}-${index}`}
                      >
                        <strong>{block.name}</strong>
                        <span>{block.detail}</span>
                        <small>{block.time}</small>
                      </div>
                    ))}
                </div>
              ))}
            </div>
          ))}
        </div>
      </section>

    </>
  )
}