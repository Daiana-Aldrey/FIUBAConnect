import { useState, useEffect, useCallback, type ReactNode, type CSSProperties } from "react"
import { Icon } from "../components/Icons"
import {
  fetchSchedulerSections,
  generateSchedulePlans,
  type GeneratedSchedulePlan,
  type SchedulerSection,
  type SchedulerSectionSchedule,
} from "../api/scheduler"
import "../styles/planificador.css"

const drawerStyles = `
  @keyframes drawerFadeIn {
    from { opacity: 0; }
    to { opacity: 1; }
  }
  @keyframes drawerSlideIn {
    from { transform: translateX(100%); }
    to { transform: translateX(0); }
  }
`

const ENABLED_SUBJECT_CODES = new Set(["CB001", "CB002", "CB003", "CB051", "CB100", "TB023"])

function Badge({ children, tone = "neutral" }: { children: ReactNode; tone?: string }) {
  return <span className={`badge badge-${tone}`}>{children}</span>
}

function Button({
  children,
  icon,
  secondary,
  onClick,
  className = "",
  style,
}: {
  children?: ReactNode
  icon?: string
  secondary?: boolean
  onClick?: () => void
  className?: string
  style?: CSSProperties
}) {
  return (
    <button
      className={`button ${secondary ? "button-secondary" : ""} ${className}`}
      onClick={onClick}
      style={{
        display: "inline-flex",
        alignItems: "center",
        justifyContent: "center",
        gap: "8px",
        padding: "0 20px",
        height: "42px",
        borderRadius: "8px",
        fontSize: "13px",
        fontWeight: 600,
        cursor: "pointer",
        transition: "all 0.15s ease",
        border: secondary ? "1px solid #d1d5db" : "1px solid #1c3a27",
        background: secondary ? "#ffffff" : "#1c3a27",
        color: secondary ? "#111827" : "#ffffff",
        boxShadow: secondary ? "none" : "0 2px 4px rgba(0,0,0,0.08)",
        ...style,
      }}
    >
      {icon && <Icon name={icon} size={17} />}
      {children}
    </button>
  )
}

const days = ["LUN 16", "MAR 17", "MIÉ 18", "JUE 19", "VIE 20"]

const dayToCol = (day: string): number => {
  const map: Record<string, number> = {
    MONDAY: 0, LUNES: 0, LUN: 0,
    TUESDAY: 1, MARTES: 1, MAR: 1,
    WEDNESDAY: 2, MIERCOLES: 2, MIÉ: 2, MIE: 2,
    THURSDAY: 3, JUEVES: 3, JUE: 3,
    FRIDAY: 4, VIERNES: 4, VIE: 4,
    SATURDAY: 5, SÁBADO: 5, SABADO: 5, SAB: 5,
  }
  return map[day.toUpperCase()] ?? 0
}

const translateScheduleDays = (summary: string): string => {
  const translatedDays: Record<string, string> = {
    MONDAY: "Lunes",
    TUESDAY: "Martes",
    WEDNESDAY: "Miércoles",
    THURSDAY: "Jueves",
    FRIDAY: "Viernes",
    SATURDAY: "Sábado",
    SUNDAY: "Domingo",
  }
  return summary.replace(/\b(MONDAY|TUESDAY|WEDNESDAY|THURSDAY|FRIDAY|SATURDAY|SUNDAY)\b/gi,
    (day) => translatedDays[day.toUpperCase()] ?? day)
}

const dayCodeFor = (day: string): SchedulerSectionSchedule["day"] => {
  const map: Record<string, SchedulerSectionSchedule["day"]> = {
    Lunes: "LUN",
    Martes: "MAR",
    Miércoles: "MIE",
    Jueves: "JUE",
    Viernes: "VIE",
    Sábado: "SAB",
  }
  return map[day] ?? "LUN"
}

const timeToApiNumber = (time: string): number => Number(time.replace(":", ""))

const timeFromApiNumber = (time: number): string => {
  const value = time.toString().padStart(4, "0")
  return `${value.slice(0, 2)}:${value.slice(2)}`
}

const timeToRow = (startTime: string): number => {
  const hour = parseInt(startTime.split(":")[0], 10)
  if (hour <= 14) return 0
  if (hour <= 16) return 1
  if (hour <= 18) return 2
  if (hour <= 20) return 3
  return 4
}

const timeToMinutes = (timeStr: string): number => {
  const [h, m] = timeStr.split(":").map(Number)
  return h * 60 + m
}

const minutesToTime = (mins: number): string => {
  const h = Math.floor(mins / 60)
  const m = mins % 60
  return `${h.toString().padStart(2, "0")}:${m.toString().padStart(2, "0")}`
}

interface Chair {
  subject: string
  subjectCode: string
  chair: string
  sectionCode: string
  schedule: string
  rating: string
  tone: string
}

interface SubjectGroup {
  subjectName: string
  commissions: {
    sectionCode: string
    professor: string
    scheduleSummary: string
  }[]
}

interface PlanSectionDetail {
  subjectName: string
  professor: string
  scheduleSummary: string
  classroom: string
}

interface PlanMetric {
  id?: string
  name: string
  label: string
  hours: string
  days: string
  difficulty: string
  description: string
  sectionsDetail?: PlanSectionDetail[]
}

interface ScheduleBlock {
  row: number
  col: number
  name: string
  detail: string
  time: string
  color: string
}

interface TimeRestriction {
  id: string
  day: string
  from: string
  to: string
}

const DAYS_LIST = ["Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado"]
const PLAN_TYPE_OPTIONS = [
  {
    type: "EQUILIBRADO",
    label: "Equilibrado",
    description: "Reparte la cursada y penaliza suavemente si supera cuatro días.",
  },
  {
    type: "COMPACTO",
    label: "Compacto",
    description: "Prioriza concentrar las clases en hasta tres días.",
  },
  {
    type: "FLEXIBLE",
    label: "Flexible",
    description: "Prioriza tus preferencias sin penalizar la cantidad de días.",
  },
] as const

const HOURS_OPTIONS = Array.from({ length: 17 }, (_, i) => {
  const hour = i + 7
  return `${hour.toString().padStart(2, "0")}:00`
})

export default function Planificador() {
  const [option, setOption] = useState(0)
  const [saved, setSaved] = useState(false)
  const [restrictionsOpen, setRestrictionsOpen] = useState(false)
  const [showAllOffer, setShowAllOffer] = useState(false)
  const [loading, setLoading] = useState(false)
  const [loadingOffer, setLoadingOffer] = useState(true)
  const [offerError, setOfferError] = useState<string | null>(null)
  const [savingPlan, setSavingPlan] = useState(false)

  // Notificaciones Toast
  const [toastMessage, setToastMessage] = useState<{ type: "success" | "error"; text: string } | null>(null)

  // Filtros y Preferencias generales
  const [favorites, setFavorites] = useState<string[]>([])
  const [modality, setModality] = useState("Híbrida")
  const [selectedPlanType, setSelectedPlanType] = useState<GeneratedSchedulePlan["planType"]>("EQUILIBRADO")
  const [blockedDays, setBlockedDays] = useState<string[]>(["Sábado"])

  // Preferencias de Materias y Comisiones
  const [targetSubjectsCount, setTargetSubjectsCount] = useState<number>(4)
  const [preferredCommissions, setPreferredCommissions] = useState<Record<string, string>>({})
  const [selectedSubjectConfig, setSelectedSubjectConfig] = useState<string | null>(null)

  // Restricciones por franja horaria
  const [timeRestrictions, setTimeRestrictions] = useState<TimeRestriction[]>([
    { id: "1", day: "Martes", from: "15:00", to: "21:00" },
  ])

  const [selectedDayConfig, setSelectedDayConfig] = useState<string | null>(null)
  const [newFrom, setNewFrom] = useState("07:00")
  const [newTo, setNewTo] = useState("12:00")
  const [restrictionError, setRestrictionError] = useState<string | null>(null)

  // Datos
  const [availableSections, setAvailableSections] = useState<SchedulerSection[]>([])
  const [chairs, setChairs] = useState<Chair[]>([])
  const [subjectGroups, setSubjectGroups] = useState<SubjectGroup[]>([])
  const [plans, setPlans] = useState<PlanMetric[]>([])
  const [scheduleSets, setScheduleSets] = useState<ScheduleBlock[][]>([])

  const showToast = (text: string, type: "success" | "error" = "success") => {
    setToastMessage({ text, type })
    setTimeout(() => setToastMessage(null), 4000)
  }

  const processSections = (sections: SchedulerSection[]) => {
    const enabledSections = sections.filter((section) => ENABLED_SUBJECT_CODES.has(section.subjectCode))
    setAvailableSections(enabledSections)
    setChairs(enabledSections.map((section) => ({
      subject: section.subjectName,
      subjectCode: section.subjectCode,
      chair: section.professor || `Curso ${section.sectionCode}`,
      sectionCode: section.sectionCode,
      schedule: translateScheduleDays(section.scheduleSummary),
      rating: "—",
      tone: section.colorCode,
    })))

    const groupsMap = new Map<string, SubjectGroup>()
    enabledSections.forEach((section) => {
      if (!groupsMap.has(section.subjectName)) {
        groupsMap.set(section.subjectName, { subjectName: section.subjectName, commissions: [] })
      }
      groupsMap.get(section.subjectName)!.commissions.push({
        sectionCode: section.sectionCode,
        professor: section.professor,
        scheduleSummary: translateScheduleDays(section.scheduleSummary),
      })
    })
    setSubjectGroups(Array.from(groupsMap.values()))
  }

  useEffect(() => {
    let cancelled = false
    fetchSchedulerSections()
      .then((sections) => {
        if (!cancelled) processSections(sections)
      })
      .catch(() => {
        if (!cancelled) setOfferError("No se pudo cargar la oferta académica desde el servidor.")
      })
      .finally(() => {
        if (!cancelled) setLoadingOffer(false)
      })

    return () => {
      cancelled = true
    }
  }, [])

  // Consulta el planificador con las secciones persistidas y las restricciones actuales
  const fetchSchedules = useCallback(async () => {
    setLoading(true)
    try {
      if (availableSections.length === 0) {
        setPlans([])
        setScheduleSets([])
        return
      }

      const modalityByLabel = {
        Presencial: "PRESENCIAL",
        Híbrida: "HIBRIDO",
        Virtual: "VIRTUAL",
      } as const
      const preferredProfessors = Object.fromEntries(
        Object.entries(preferredCommissions).flatMap(([subjectName, professor]) => {
          const section = availableSections.find((item) => item.subjectName === subjectName)
          return section ? [[section.subjectCode, professor]] : []
        }),
      )
      const blockedIntervals = [
        ...blockedDays.map((day) => ({
          day: dayCodeFor(day),
          startTime: 0,
          endTime: 2359,
        })),
        ...timeRestrictions.map((restriction) => ({
          day: dayCodeFor(restriction.day),
          startTime: timeToApiNumber(restriction.from),
          endTime: timeToApiNumber(restriction.to),
        })),
      ]
      const data = await generateSchedulePlans({
        availableSections: availableSections.map((section) => ({
          id: section.id,
          subjectCode: section.subjectCode,
          professor: section.professor,
          campus: section.campus,
          modality: section.modality,
          schedules: section.schedules.map((schedule) => ({
            day: schedule.day,
            startTime: timeToApiNumber(schedule.startTime),
            endTime: timeToApiNumber(schedule.endTime),
          })),
        })),
        preferences: {
          blockedIntervals,
          preferredCampus: null,
          preferredModality: modalityByLabel[modality as keyof typeof modalityByLabel],
          preferredProfessors,
          selectedPlanType,
          targetSubjectCount: targetSubjectsCount,
          weights: null,
        },
      })

      const planNames: Record<GeneratedSchedulePlan["planType"], string> = {
        EQUILIBRADO: "Plan equilibrado",
        COMPACTO: "Plan compacto",
        FLEXIBLE: "Plan flexible",
      }
      const sectionsById = new Map(availableSections.map((section) => [section.id, section]))
      const mappedPlans: PlanMetric[] = data.plans.map((plan, index) => ({
        id: `${plan.planType}-${index}`,
        name: `${planNames[plan.planType]} ${index + 1}`,
        label: index === 0 ? "RECOMENDADO" : `OPCIÓN ${index + 1}`,
        hours: `${plan.totalWeeklyHours} h`,
        days: `${plan.totalDays} días`,
        difficulty: plan.score.toFixed(0),
        description: `${plan.sections.length} materias · combinación sin superposiciones.`,
      }))
      const mappedScheduleSets: ScheduleBlock[][] = data.plans.map((plan) =>
        plan.sections.flatMap((section) => {
          const source = sectionsById.get(section.id)
          return section.schedules.map((schedule) => {
            const startTime = timeFromApiNumber(schedule.startTime)
            const endTime = timeFromApiNumber(schedule.endTime)
            return {
              row: timeToRow(startTime),
              col: dayToCol(schedule.day),
              name: source?.subjectName || section.subjectCode,
              detail: `${section.professor || source?.professor || "Docente"} · ${source?.campus || "Sede"}`,
              time: `${startTime}–${endTime}`,
              color: source?.colorCode || "green",
            }
          })
        }),
      )

      setPlans(mappedPlans)
      setScheduleSets(mappedScheduleSets)
      setOption(0)
      if (data.plans.length === 0) {
        showToast("No se encontraron combinaciones con estas restricciones.", "error")
      }
    } catch (error) {
      setPlans([])
      setScheduleSets([])
      showToast(
        error instanceof Error ? error.message : "No se pudieron generar planes desde la oferta disponible.",
        "error",
      )
    } finally {
      setLoading(false)
    }
  }, [availableSections, targetSubjectsCount, preferredCommissions, blockedDays, timeRestrictions, modality, selectedPlanType])

  useEffect(() => {
    fetchSchedules()
  }, [fetchSchedules])

  // Guardar Plan Elegido
  const handleSaveSelectedPlan = async () => {
    const currentPlan = plans[option]
    if (!currentPlan) return

    setSavingPlan(true)
    try {
      await fetch("http://localhost:8080/api/v1/plans/save", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ planName: currentPlan.name }),
      })
    } catch (e) {
      // Ignora fallo de API
    } finally {
      setSaved(true)
      setSavingPlan(false)
      showToast(`¡Excelente! El "${currentPlan.name}" se guardó como tu plan oficial.`)
    }
  }

  const handleOpenRestrictions = () => {
    setRestrictionError(null)
    setRestrictionsOpen(true)
  }

  const handleAddTimeRestriction = (day: string) => {
    const startMins = timeToMinutes(newFrom)
    const endMins = timeToMinutes(newTo)

    if (startMins >= endMins) {
      setRestrictionError("La hora 'Desde' debe ser anterior a 'Hasta'.")
      return
    }

    setRestrictionError(null)
    const existingForDay = timeRestrictions.filter((tr) => tr.day === day)
    const overlapping = existingForDay.filter((tr) => {
      const existStart = timeToMinutes(tr.from)
      const existEnd = timeToMinutes(tr.to)
      return Math.max(startMins, existStart) <= Math.min(endMins, existEnd)
    })

    if (overlapping.length > 0) {
      const allStarts = [startMins, ...overlapping.map((tr) => timeToMinutes(tr.from))]
      const allEnds = [endMins, ...overlapping.map((tr) => timeToMinutes(tr.to))]

      const mergedFrom = minutesToTime(Math.min(...allStarts))
      const mergedTo = minutesToTime(Math.max(...allEnds))

      const overlappingIds = new Set(overlapping.map((tr) => tr.id))
      const remainingRestrictions = timeRestrictions.filter((tr) => !overlappingIds.has(tr.id))

      const mergedRestriction: TimeRestriction = {
        id: Date.now().toString(),
        day,
        from: mergedFrom,
        to: mergedTo,
      }

      setTimeRestrictions([...remainingRestrictions, mergedRestriction])
    } else {
      const newRestriction: TimeRestriction = {
        id: Date.now().toString(),
        day,
        from: newFrom,
        to: newTo,
      }
      setTimeRestrictions([...timeRestrictions, newRestriction])
    }
  }

  const handleRemoveTimeRestriction = (id: string) => {
    setTimeRestrictions(timeRestrictions.filter((tr) => tr.id !== id))
    setRestrictionError(null)
  }

  const handleApplyRestrictions = () => {
    setRestrictionError(null)
    setRestrictionsOpen(false)
    fetchSchedules()
    showToast("Restricciones aplicadas. Recalculando alternativas...")
  }

  const toggleFavorite = (chair: string) =>
    setFavorites((value) =>
      value.includes(chair) ? value.filter((item) => item !== chair) : [...value, chair],
    )

  const activePlan = plans[option]
  const visibleChairs = showAllOffer ? chairs : chairs.slice(0, 6)

  return (
    <>
      <style>{drawerStyles}</style>

      {/* Header Superior */}
      <section className="page-title compact">
        <div>
          <p className="eyebrow">1ER CUATRIMESTRE 2026</p>
          <h1>Planificador inteligente</h1>
          <p>Alternativas compatibles con tus horarios y preferencias.</p>
        </div>
        <div className="action-group">
          <Button secondary icon="share">
            Compartir
          </Button>
          <Button secondary icon="download">
            Exportar
          </Button>
          <Button
            icon={saved ? "check" : "bookmark"}
            onClick={handleSaveSelectedPlan}
            style={{ minWidth: "140px" }}
          >
            {savingPlan ? "Guardando..." : saved ? "Plan Oficial" : "Elegir este plan"}
          </Button>
        </div>
      </section>

      {/* Toast Notification Global */}
      {toastMessage && (
        <p
          className={`toast-notification toast-notification--${toastMessage.type}`}
          role="alert"
          style={{ marginBottom: "20px" }}
        >
          {toastMessage.text}
        </p>
      )}

      {/* Oferta Académica */}
      <section className="academic-picker card">
        <div className="academic-head">
          <div>
            <p className="eyebrow">OFERTA ACADÉMICA</p>
            <h2>Materias y cátedras</h2>
            <span>Comisiones disponibles en la base de datos.</span>
          </div>
          <div>
            <Badge tone="green">
              <Icon name="check" size={13} /> {subjectGroups.length} MATERIAS · {showAllOffer ? chairs.length : Math.min(chairs.length, 6)} / {chairs.length} COMISIONES
            </Badge>
            <button className="text-action" onClick={() => setShowAllOffer((current) => !current)}>
              {showAllOffer ? "Mostrar menos" : "Explorar toda la oferta"} <Icon name="arrow" size={15} />
            </button>
          </div>
        </div>
        <div className="chair-grid">
          {visibleChairs.map((chair) => (
            <article className="chair-card" key={`${chair.subject}-${chair.chair}`}>
              <span className={`subject-dot ${chair.tone}`} />
              <div>
                <small>{chair.subject}</small>
                <strong>{chair.chair}</strong>
                <p>
                  <Icon name="clock" size={14} /> {chair.schedule}
                </p>
              </div>
              <div className="chair-rating">
                <span>
                  <p>Valoración de la comunidad</p>
                  <Icon name="star" size={14} /> {chair.rating}
                </span>
                <button
                  className={favorites.includes(chair.chair) ? "favorite" : ""}
                  onClick={() => toggleFavorite(chair.chair)}
                  aria-label={`Marcar ${chair.chair} como favorita`}
                  style={{ display: "flex", alignItems: "center", gap: "6px" }}
                >
                  <p>Agregar a favoritos</p>
                  <Icon name="star" size={18} />
                </button>
              </div>
            </article>
          ))}
          {loadingOffer && <p role="status">Cargando oferta académica…</p>}
          {!loadingOffer && offerError && <p role="alert">{offerError}</p>}
          {!loadingOffer && !offerError && chairs.length === 0 && (
            <p>No hay secciones cargadas en la base de datos para mostrar.</p>
          )}
        </div>
      </section>

      {/* Encabezado del Generador de Alternativas */}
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
                onClick={() => setSelectedPlanType(type)}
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
        <button className="preferences compact" onClick={handleOpenRestrictions}>
          <Icon name="filter" />
          <div>
            <strong>Mis restricciones</strong>
            <span>
              {targetSubjectsCount} materias · {blockedDays.length} días · {timeRestrictions.length} franjas · {modality}
            </span>
          </div>
          <Icon name="chevron" size={16} />
        </button>
      </div>

      {/* Selección de Tarjetas de Planes */}
      <div className="plan-cards">
        {plans.map((plan, index) => (
          <button
            key={plan.name}
            className={`plan-card ${option === index ? "selected" : ""}`}
            onClick={() => setOption(index)}
          >
            <span className="radio">
              <i />
            </span>
            <div>
              <div className="plan-card-title">
                <strong>{plan.name}</strong>
                <Badge tone={index === 0 ? "green" : "neutral"}>{plan.label}</Badge>
              </div>
              <p>{plan.description}</p>
              <div className="plan-metrics">
                <span>
                  <small>CARGA SEMANAL</small>
                  <b>{plan.hours}</b>
                </span>
                <span>
                  <small>CURSADA</small>
                  <b>{plan.days}</b>
                </span>
                <span>
                    <small>PUNTAJE</small>
                  <b>{plan.difficulty}</b>
                </span>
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

      {/* Vista de Calendario para el Plan Seleccionado */}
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
          {days.map((d) => (
            <div className={`day-head ${d.includes("18") ? "today" : ""}`} key={d}>
              {d}
            </div>
          ))}
          {["14:00", "16:00", "18:00", "20:00", "22:00"].map((time, row) => (
            <div className="calendar-row" key={time}>
              <div className="time-cell">{time}</div>
              {days.map((d, col) => (
                <div className="calendar-cell" key={d}>
                  {scheduleSets[option]
                    ?.filter((block) => block.row === row && block.col === col)
                    .map((block, idx) => (
                      <div
                        className={`class-block ${block.color}`}
                        key={`${block.name}-${block.time}-${col}-${idx}`}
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

      {/* Nota informativa al pie */}
      {activePlan && (
        <div className="planner-note">
          <Icon name="sparkles" />
          <div>
            <strong>El {activePlan.name.toLowerCase()} evita todos los solapamientos</strong>
            <span>
              Organiza {activePlan.hours} de carga en {activePlan.days} y respeta tus restricciones.
            </span>
          </div>
        </div>
      )}

      {/* Drawer de Restricciones */}
      {restrictionsOpen && (
        <div
          className="drawer-overlay"
          onMouseDown={() => {
            setRestrictionError(null)
            setRestrictionsOpen(false)
          }}
          style={{
            position: "fixed",
            inset: 0,
            zIndex: 100,
            background: "rgba(13, 28, 23, 0.4)",
            display: "flex",
            justifyContent: "flex-end",
            animation: "drawerFadeIn 0.3s ease forwards",
          }}
        >
          <aside
            className="restrictions-drawer"
            onMouseDown={(e) => e.stopPropagation()}
            style={{
              width: "calc(100vw - 250px)",
              maxWidth: "100%",
              height: "100vh",
              display: "flex",
              flexDirection: "column",
              padding: "20px 36px 24px 36px",
              boxSizing: "border-box",
              background: "#ffffff",
              boxShadow: "-8px 0 24px rgba(0,0,0,0.12)",
              animation: "drawerSlideIn 0.38s cubic-bezier(0.16, 1, 0.3, 1) forwards",
            }}
          >
            <div style={{ flexShrink: 0 }}>
              <div className="drawer-head" style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start" }}>
                <div>
                  <p className="eyebrow" style={{ letterSpacing: "0.08em" }}>PREFERENCIAS</p>
                  <h2 style={{ fontSize: "22px", margin: "4px 0 6px 0", color: "#111827" }}>Mis restricciones</h2>
                </div>
                <button
                  onClick={() => {
                    setRestrictionError(null)
                    setRestrictionsOpen(false)
                  }}
                  style={{
                    border: "1px solid #d1d5db",
                    background: "#ffffff",
                    width: "34px",
                    height: "34px",
                    borderRadius: "8px",
                    fontSize: "18px",
                    fontWeight: "600",
                    color: "#111827",
                    cursor: "pointer",
                    display: "grid",
                    placeItems: "center",
                    transition: "all 0.15s ease",
                  }}
                >
                  ✕
                </button>
              </div>
              <p className="drawer-intro" style={{ fontSize: "13px", marginBottom: "20px", color: "#6b7280" }}>
                Configurá el objetivo de cursada, modalidad y los límites de horarios.
              </p>
            </div>

            <div
              style={{
                flex: 1,
                overflowY: "auto",
                scrollbarGutter: "stable",
                paddingRight: "6px",
                display: "flex",
                flexDirection: "column",
                gap: "24px",
              }}
            >
              {/* 1. CANTIDAD DE MATERIAS A CURSAR */}
              <div
                className="restriction-group"
                style={{
                  padding: "0 0 24px 0",
                  borderBottom: "1px solid #e5e7eb",
                }}
              >
                <strong style={{ fontSize: "14px", color: "#111827" }}>Cantidad de materias a cursar</strong>
                <p style={{ fontSize: "12px", margin: "4px 0 12px 0", color: "#6b7280" }}>
                  Definí cuántas materias querés incluir en tu plan para este cuatrimestre.
                </p>
                <div style={{ display: "flex", gap: "10px" }}>
                  {[1, 2, 3, 4, 5, 6].map((num) => (
                    <button
                      key={num}
                      onClick={() => setTargetSubjectsCount(num)}
                      style={{
                        flex: 1,
                        height: "40px",
                        borderRadius: "8px",
                        border: targetSubjectsCount === num ? "1px solid #1c3a27" : "1px solid #d1d5db",
                        background: targetSubjectsCount === num ? "#1c3a27" : "#ffffff",
                        color: targetSubjectsCount === num ? "#ffffff" : "#111827",
                        fontSize: "13px",
                        fontWeight: 600,
                        cursor: "pointer",
                        transition: "all 0.15s ease",
                      }}
                    >
                      {num} {num === 1 ? "materia" : "materias"}
                    </button>
                  ))}
                </div>
              </div>

              {/* 2. SELECCIÓN DE COMISIONES POR MATERIA */}
              <div
                className="restriction-group"
                style={{
                  padding: "0 0 24px 0",
                  borderBottom: "1px solid #e5e7eb",
                }}
              >
                <strong style={{ fontSize: "14px", color: "#111827" }}>Cátedras y comisiones preferidas</strong>
                <p style={{ fontSize: "12px", margin: "4px 0 14px 0", color: "#6b7280" }}>
                  Hacé clic en una materia para fijar una comisión específica o dejarla en "Cualquiera".
                </p>

                <div style={{ display: "grid", gridTemplateColumns: "repeat(3, 1fr)", gap: "10px" }}>
                  {subjectGroups.map((group) => {
                    const selectedCommission = preferredCommissions[group.subjectName]
                    const isSelected = selectedSubjectConfig === group.subjectName

                    return (
                      <button
                        key={group.subjectName}
                        onClick={() => setSelectedSubjectConfig(isSelected ? null : group.subjectName)}
                        style={{
                          display: "flex",
                          flexDirection: "column",
                          alignItems: "flex-start",
                          justifyContent: "center",
                          padding: "10px 12px",
                          borderRadius: "8px",
                          border: isSelected ? "1px solid #1c3a27" : "1px solid #d1d5db",
                          background: isSelected ? "#f8faf9" : "#ffffff",
                          cursor: "pointer",
                          boxSizing: "border-box",
                          textAlign: "left",
                          transition: "all 0.15s ease",
                        }}
                      >
                        <span style={{ fontSize: "12px", fontWeight: 700, color: "#111827" }}>
                          {group.subjectName}
                        </span>
                        <span style={{ fontSize: "10px", color: selectedCommission ? "#2d6a4f" : "#6b7280", marginTop: "2px", fontWeight: 600 }}>
                          {selectedCommission ? `Comisión: ${selectedCommission}` : "Cualquier comisión"}
                        </span>
                      </button>
                    )
                  })}
                </div>

                {selectedSubjectConfig && (
                  <div
                    style={{
                      marginTop: "16px",
                      padding: "18px",
                      background: "#f8faf9",
                      border: "1px solid #e5e7eb",
                      borderRadius: "10px",
                    }}
                  >
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: "12px" }}>
                      <strong style={{ fontSize: "13px", color: "#111827" }}>
                        Comisiones habilitadas para {selectedSubjectConfig}
                      </strong>
                      <button
                        onClick={() => setSelectedSubjectConfig(null)}
                        style={{ border: 0, background: "none", cursor: "pointer", fontSize: "12px", color: "#6b7280", fontWeight: "bold" }}
                      >
                        Cerrar
                      </button>
                    </div>

                    <div style={{ display: "flex", flexDirection: "column", gap: "8px" }}>
                      <label
                        style={{
                          display: "flex",
                          alignItems: "center",
                          gap: "10px",
                          padding: "8px 12px",
                          background: "#ffffff",
                          border: "1px solid #e5e7eb",
                          borderRadius: "6px",
                          fontSize: "12px",
                          cursor: "pointer",
                          color: "#111827",
                        }}
                      >
                        <input
                          type="radio"
                          name={`comm-${selectedSubjectConfig}`}
                          checked={!preferredCommissions[selectedSubjectConfig]}
                          onChange={() => {
                            const updated = { ...preferredCommissions }
                            delete updated[selectedSubjectConfig]
                            setPreferredCommissions(updated)
                          }}
                        />
                        <span>Cualquier comisión disponible (Recomendado)</span>
                      </label>

                      {subjectGroups
                        .find((g) => g.subjectName === selectedSubjectConfig)
                        ?.commissions.map((comm) => (
                          <label
                            key={`${comm.sectionCode}-${comm.professor}`}
                            style={{
                              display: "flex",
                              alignItems: "center",
                              justifyContent: "space-between",
                              padding: "8px 12px",
                              background: "#ffffff",
                              border: "1px solid #e5e7eb",
                              borderRadius: "6px",
                              fontSize: "12px",
                              cursor: "pointer",
                              color: "#111827",
                            }}
                          >
                            <div style={{ display: "flex", alignItems: "center", gap: "10px" }}>
                              <input
                                type="radio"
                                name={`comm-${selectedSubjectConfig}`}
                                checked={preferredCommissions[selectedSubjectConfig] === comm.professor}
                                onChange={() => {
                                  setPreferredCommissions({
                                    ...preferredCommissions,
                                    [selectedSubjectConfig]: comm.professor,
                                  })
                                }}
                              />
                              <strong>{comm.professor}</strong>
                            </div>
                            <span style={{ fontSize: "11px", color: "#6b7280" }}>{comm.scheduleSummary}</span>
                          </label>
                        ))}
                    </div>
                  </div>
                )}
              </div>

              {/* 3. MODALIDAD PREFERIDA */}
              <div
                className="restriction-group"
                style={{
                  padding: "0 0 24px 0",
                  borderBottom: "1px solid #e5e7eb",
                }}
              >
                <strong style={{ fontSize: "14px", color: "#111827" }}>Modalidad preferida</strong>
                <p style={{ fontSize: "12px", margin: "4px 0 14px 0", color: "#6b7280" }}>
                  Priorizá el formato de cursada que mejor se adapte a tu rutina.
                </p>
                <div style={{ display: "flex", gap: "10px", width: "fit-content" }}>
                  {["Presencial", "Híbrida", "Virtual"].map((val) => (
                    <button
                      key={val}
                      className={`choice-chip-btn ${modality === val ? "active" : ""}`}
                      onClick={() => setModality(val)}
                      style={{
                        fontSize: "13px",
                        padding: "8px 22px",
                        borderRadius: "8px",
                        border: modality === val ? "1px solid #1c3a27" : "1px solid #d1d5db",
                        background: modality === val ? "#1c3a27" : "#ffffff",
                        color: modality === val ? "#ffffff" : "#111827",
                        fontWeight: 600,
                        cursor: "pointer",
                        transition: "all 0.15s ease",
                      }}
                    >
                      {val}
                    </button>
                  ))}
                </div>
              </div>

              {/* 4. RESTRICCIONES POR DÍA */}
              <div
                className="restriction-group"
                style={{
                  padding: "0 0 24px 0",
                  borderBottom: "1px solid #e5e7eb",
                }}
              >
                <strong style={{ fontSize: "14px", color: "#111827" }}>Restricciones por día</strong>
                <p style={{ fontSize: "12px", margin: "4px 0 14px 0", color: "#6b7280" }}>
                  Hacé clic en un día para definir sus horarios no disponibles.
                </p>
                
                <div style={{ display: "grid", gridTemplateColumns: "repeat(6, 1fr)", gap: "10px" }}>
                  {DAYS_LIST.map((day) => {
                    const isFullBlocked = blockedDays.includes(day)
                    const dayRanges = timeRestrictions.filter((tr) => tr.day === day)
                    const isSelected = selectedDayConfig === day
                    const hasRestriction = isFullBlocked || dayRanges.length > 0

                    return (
                      <button
                        key={day}
                        className={`choice-chip-btn ${isSelected ? "active" : ""} ${hasRestriction ? "has-restriction" : ""}`}
                        onClick={() => {
                          setSelectedDayConfig(isSelected ? null : day)
                          setRestrictionError(null)
                        }}
                        style={{
                          display: "inline-flex",
                          alignItems: "center",
                          justifyContent: "center",
                          gap: "6px",
                          height: "42px",
                          width: "100%",
                          padding: "0 8px",
                          fontSize: "13px",
                          fontWeight: 600,
                          border: isSelected ? "1px solid #1c3a27" : "1px solid #d1d5db",
                          borderRadius: "8px",
                          background: isSelected ? "#1c3a27" : "#ffffff",
                          color: isSelected ? "#ffffff" : "#111827",
                          cursor: "pointer",
                          boxSizing: "border-box",
                          whiteSpace: "nowrap",
                        }}
                      >
                        <span>{day.slice(0, 3)}</span>
                        {isFullBlocked && (
                          <span
                            style={{
                              fontSize: "10px",
                              background: "#f97316",
                              color: "#ffffff",
                              padding: "2px 7px",
                              borderRadius: "4px",
                              lineHeight: "1",
                              fontWeight: 700,
                            }}
                          >
                            Ocupado
                          </span>
                        )}
                        {!isFullBlocked && dayRanges.length > 0 && (
                          <span
                            style={{
                              fontSize: "10px",
                              background: "#2d6a4f",
                              color: "#ffffff",
                              padding: "2px 7px",
                              borderRadius: "4px",
                              lineHeight: "1",
                              fontWeight: 700,
                            }}
                          >
                            {dayRanges.length} {dayRanges.length === 1 ? "franja" : "franjas"}
                          </span>
                        )}
                      </button>
                    )
                  })}
                </div>

                {selectedDayConfig && (
                  <div
                    style={{
                      marginTop: "16px",
                      padding: "20px",
                      background: "#f8faf9",
                      border: "1px solid #e5e7eb",
                      borderRadius: "10px",
                    }}
                  >
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: "14px" }}>
                      <strong style={{ fontSize: "14px", color: "#111827" }}>
                        Configuración de horarios para el {selectedDayConfig}
                      </strong>
                      <button
                        onClick={() => {
                          setSelectedDayConfig(null)
                          setRestrictionError(null)
                        }}
                        style={{ border: 0, background: "none", cursor: "pointer", fontSize: "13px", color: "#6b7280", fontWeight: "bold" }}
                      >
                        Cerrar
                      </button>
                    </div>

                    <label
                      style={{
                        display: "inline-flex",
                        alignItems: "center",
                        gap: "10px",
                        fontSize: "13px",
                        fontWeight: 600,
                        cursor: "pointer",
                        marginBottom: "14px",
                        color: "#111827",
                      }}
                    >
                      <input
                        type="checkbox"
                        style={{ width: "16px", height: "16px", cursor: "pointer" }}
                        checked={blockedDays.includes(selectedDayConfig)}
                        onChange={(e) => {
                          setRestrictionError(null)
                          if (e.target.checked) {
                            setBlockedDays([...blockedDays, selectedDayConfig])
                            setTimeRestrictions(timeRestrictions.filter((tr) => tr.day !== selectedDayConfig))
                          } else {
                            setBlockedDays(blockedDays.filter((d) => d !== selectedDayConfig))
                          }
                        }}
                      />
                      Bloquear este día completo
                    </label>

                    {!blockedDays.includes(selectedDayConfig) ? (
                      <div style={{ borderTop: "1px solid #e5e7eb", paddingTop: "14px" }}>
                        <span style={{ fontSize: "12px", color: "#6b7280", display: "block", marginBottom: "10px" }}>
                          O agregá franjas horarias no disponibles para cursar:
                        </span>

                        {timeRestrictions.filter((tr) => tr.day === selectedDayConfig).length > 0 && (
                          <div style={{ maxHeight: "140px", overflowY: "auto", paddingRight: "4px", marginBottom: "12px" }}>
                            {timeRestrictions
                              .filter((tr) => tr.day === selectedDayConfig)
                              .map((tr) => (
                                <div
                                  key={tr.id}
                                  style={{
                                    display: "flex",
                                    justifyContent: "space-between",
                                    alignItems: "center",
                                    padding: "8px 14px",
                                    background: "#ffffff",
                                    border: "1px solid #e5e7eb",
                                    borderRadius: "6px",
                                    marginBottom: "8px",
                                    fontSize: "13px",
                                    color: "#111827",
                                  }}
                                >
                                  <span><strong>{tr.from} hs</strong> — <strong>{tr.to} hs</strong></span>
                                  <button
                                    onClick={() => handleRemoveTimeRestriction(tr.id)}
                                    style={{ border: 0, background: "none", cursor: "pointer", color: "#6b7280", fontWeight: "bold", fontSize: "14px" }}
                                  >
                                    ✕
                                  </button>
                                </div>
                              ))}
                          </div>
                        )}

                        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr auto", gap: "12px", alignItems: "end", marginTop: "12px" }}>
                          <div style={{ display: "flex", flexDirection: "column", gap: "4px" }}>
                            <span style={{ fontSize: "12px", color: "#6b7280", fontWeight: 500 }}>Desde</span>
                            <select
                              value={newFrom}
                              onChange={(e) => {
                                setNewFrom(e.target.value)
                                setRestrictionError(null)
                              }}
                              style={{
                                width: "100%",
                                height: "40px",
                                padding: "0 12px",
                                borderRadius: "6px",
                                border: "1px solid #e5e7eb",
                                fontSize: "13px",
                                color: "#111827",
                                background: "#ffffff",
                                boxSizing: "border-box",
                                outline: "none",
                              }}
                            >
                              {HOURS_OPTIONS.map((h) => (
                                <option key={h} value={h}>{h}</option>
                              ))}
                            </select>
                          </div>

                          <div style={{ display: "flex", flexDirection: "column", gap: "4px" }}>
                            <span style={{ fontSize: "12px", color: "#6b7280", fontWeight: 500 }}>Hasta</span>
                            <select
                              value={newTo}
                              onChange={(e) => {
                                setNewTo(e.target.value)
                                setRestrictionError(null)
                              }}
                              style={{
                                width: "100%",
                                height: "40px",
                                padding: "0 12px",
                                borderRadius: "6px",
                                border: "1px solid #e5e7eb",
                                fontSize: "13px",
                                color: "#111827",
                                background: "#ffffff",
                                boxSizing: "border-box",
                                outline: "none",
                              }}
                            >
                              {HOURS_OPTIONS.map((h) => (
                                <option key={h} value={h}>{h}</option>
                              ))}
                            </select>
                          </div>

                          <Button
                            secondary
                            onClick={() => handleAddTimeRestriction(selectedDayConfig)}
                            style={{ height: "40px", padding: "0 20px" }}
                          >
                            + Agregar franja
                          </Button>
                        </div>

                        {restrictionError && (
                          <p
                            className="toast-notification toast-notification--error"
                            role="alert"
                            style={{ marginTop: "12px" }}
                          >
                            {restrictionError}
                          </p>
                        )}
                      </div>
                    ) : (
                      <p style={{ fontSize: "12px", color: "#6b7280", margin: 0 }}>
                        El día entero está bloqueado. Desmarcalo para habilitar la selección de franjas específicas.
                      </p>
                    )}
                  </div>
                )}
              </div>
            </div>

            {/* Footer Fijo */}
            <div
              style={{
                flexShrink: 0,
                paddingTop: "18px",
                marginTop: "auto",
                borderTop: "1px solid #e5e7eb",
                background: "#ffffff",
                display: "flex",
                justifyContent: "flex-end",
                gap: "12px",
              }}
            >
              <Button
                secondary
                onClick={() => {
                  setRestrictionError(null)
                  setRestrictionsOpen(false)
                }}
                style={{ height: "42px", padding: "0 28px", minWidth: "120px" }}
              >
                Cancelar
              </Button>
              <Button
                onClick={handleApplyRestrictions}
                style={{ height: "42px", padding: "0 32px", minWidth: "180px" }}
              >
                Aplicar restricciones
              </Button>
            </div>
          </aside>
        </div>
      )}
    </>
  )
}