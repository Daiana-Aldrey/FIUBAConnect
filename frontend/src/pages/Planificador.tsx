import { useState, useEffect, useCallback, type ReactNode, type CSSProperties } from "react"
import { Icon } from "../components/Icons"
import AcademicOffer from "../components/planificador/AcademicOffer"
import RestrictionsDrawer from "../components/planificador/RestrictionsDrawer"
import ScheduleCalendar from "../components/planificador/ScheduleCalendar"
import { drawerStyles, ENABLED_SUBJECT_CODES } from "../components/planificador/constants"
import { dayCodeFor, dayToCol, minutesToTime, timeFromApiNumber, timeToApiNumber, timeToMinutes, timeToRow, translateScheduleDays } from "../components/planificador/utils"
import type { Chair, PlanMetric, ScheduleBlock, SubjectGroup, TimeRestriction } from "../components/planificador/types"
import {
  fetchSchedulerSections,
  generateSchedulePlans,
  type GeneratedSchedulePlan,
  type SchedulerSection,
} from "../api/scheduler"
import "../styles/planificador.css"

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

  // Guardar y Exportar Plan Elegido a la Agenda
  const handleSaveSelectedPlan = async () => {
    const currentPlan = plans[option]
    const currentScheduleBlocks = scheduleSets[option] || []
    if (!currentPlan) return

    setSavingPlan(true)
    const dayNames = ["Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado"]
    const agendaEvents = currentScheduleBlocks.map((block, idx) => ({
      id: `agenda-event-${Date.now()}-${idx}`,
      title: block.name,
      detail: block.detail,
      day: dayNames[block.col] || "Lunes",
      time: block.time,
      color: block.color,
    }))

    try {
      await fetch("http://localhost:8080/api/v1/plans/save", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          planName: currentPlan.name,
          planId: currentPlan.id,
          events: agendaEvents,
        }),
      })
    } catch (e) {
      console.warn("Servidor no disponible. Guardando agenda localmente...")
    } finally {
      // Exportar localmente para sincronizar con el componente Agenda
      localStorage.setItem("agenda_events", JSON.stringify(agendaEvents))
      localStorage.setItem("official_plan_name", currentPlan.name)
      window.dispatchEvent(new CustomEvent("agenda-updated", { detail: agendaEvents }))

      setSaved(true)
      setSavingPlan(false)
      showToast(`¡Plan guardado! Las materias se exportaron a tu agenda.`)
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
          <div className="action-group" style={{ display: "flex", gap: "10px", alignItems: "center" }}>
      {/* Botón Compartir */}
      <button
        type="button"
        onClick={() => showToast("Enlace de planificador copiado al portapapeles.")}
        style={{
          display: "inline-flex",
          alignItems: "center",
          gap: "8px",
          height: "40px",
          padding: "0 18px",
          borderRadius: "8px",
          border: "1px solid #d1d5db",
          background: "#ffffff",
          color: "#111827",
          fontSize: "13px",
          fontWeight: 600,
          cursor: "pointer",
          boxShadow: "0 1px 2px rgba(0,0,0,0.05)",
        }}
      >
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <circle cx="18" cy="5" r="3" />
          <circle cx="6" cy="12" r="3" />
          <circle cx="18" cy="19" r="3" />
          <line x1="8.59" y1="13.51" x2="15.42" y2="17.49" />
          <line x1="15.41" y1="6.51" x2="8.59" y2="10.49" />
        </svg>
        Compartir
      </button>

      {/* Botón Exportar */}
      <button
        type="button"
        onClick={() => showToast("Exportando horarios en formato ICS/PDF...")}
        style={{
          display: "inline-flex",
          alignItems: "center",
          gap: "8px",
          height: "40px",
          padding: "0 18px",
          borderRadius: "8px",
          border: "1px solid #d1d5db",
          background: "#ffffff",
          color: "#111827",
          fontSize: "13px",
          fontWeight: 600,
          cursor: "pointer",
          boxShadow: "0 1px 2px rgba(0,0,0,0.05)",
        }}
      >
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
          <polyline points="7 10 12 15 17 10" />
          <line x1="12" y1="15" x2="12" y2="3" />
        </svg>
        Exportar
      </button>

      {/* Botón Guardar Plan */}
      <button
        type="button"
        onClick={handleSaveSelectedPlan}
        disabled={savingPlan}
        style={{
          display: "inline-flex",
          alignItems: "center",
          gap: "8px",
          height: "40px",
          padding: "0 20px",
          borderRadius: "8px",
          border: "1px solid #1c3a27",
          background: "#1c3a27",
          color: "#ffffff",
          fontSize: "13px",
          fontWeight: 600,
          cursor: "pointer",
          boxShadow: "0 2px 4px rgba(0,0,0,0.08)",
          minWidth: "145px",
          justifyContent: "center",
        }}
      >
        {saved ? (
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
            <polyline points="20 6 9 17 4 12" />
          </svg>
        ) : (
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
            <path d="M19 21l-7-5-7 5V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2z" />
          </svg>
        )}
        {savingPlan ? "Guardando..." : saved ? "Plan guardado" : "Guardar plan"}
      </button>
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

      <AcademicOffer
        chairs={chairs}
        subjectCount={subjectGroups.length}
        showAllOffer={showAllOffer}
        loading={loadingOffer}
        error={offerError}
        favorites={favorites}
        onToggleShowAll={() => setShowAllOffer((current) => !current)}
        onToggleFavorite={toggleFavorite}
      />

      <ScheduleCalendar
        plans={plans}
        scheduleSets={scheduleSets}
        option={option}
        loading={loading}
        selectedPlanType={selectedPlanType}
        onSelectOption={setOption}
        onSelectPlanType={setSelectedPlanType}
        onOpenRestrictions={handleOpenRestrictions}
        targetSubjectsCount={targetSubjectsCount}
        blockedDayCount={blockedDays.length}
        timeRestrictionCount={timeRestrictions.length}
        modality={modality}
      />

      <RestrictionsDrawer
        open={restrictionsOpen}
        targetSubjectsCount={targetSubjectsCount}
        setTargetSubjectsCount={setTargetSubjectsCount}
        preferredCommissions={preferredCommissions}
        setPreferredCommissions={setPreferredCommissions}
        selectedSubjectConfig={selectedSubjectConfig}
        setSelectedSubjectConfig={setSelectedSubjectConfig}
        subjectGroups={subjectGroups}
        modality={modality}
        setModality={setModality}
        blockedDays={blockedDays}
        setBlockedDays={setBlockedDays}
        timeRestrictions={timeRestrictions}
        setTimeRestrictions={setTimeRestrictions}
        selectedDayConfig={selectedDayConfig}
        setSelectedDayConfig={setSelectedDayConfig}
        newFrom={newFrom}
        setNewFrom={setNewFrom}
        newTo={newTo}
        setNewTo={setNewTo}
        restrictionError={restrictionError}
        setRestrictionError={setRestrictionError}
        onAddTimeRestriction={handleAddTimeRestriction}
        onRemoveTimeRestriction={handleRemoveTimeRestriction}
        onApply={handleApplyRestrictions}
        onClose={() => {
          setRestrictionError(null)
          setRestrictionsOpen(false)
        }}
      />
    </>
  )
}