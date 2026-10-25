import { useState, useEffect, useCallback } from "react"
import { addAgendaEvent, deleteAgendaEvent, type AgendaEvent } from "../api/agenda"
import AcademicOffer from "../components/planificador/AcademicOffer"
import RestrictionsDrawer from "../components/planificador/RestrictionsDrawer"
import ScheduleCalendar from "../components/planificador/ScheduleCalendar"
import { drawerStyles, ENABLED_SUBJECT_CODES } from "../components/planificador/constants"
import { dayCodeFor, dayToCol, minutesToTime, nextScheduleDate, timeFromApiNumber, timeToApiNumber, timeToMinutes, timeToRow, translateScheduleDays } from "../components/planificador/utils"
import type { Chair, PlanMetric, ScheduleBlock, SubjectGroup, TimeRestriction } from "../components/planificador/types"
import {
  fetchSchedulerSections,
  generateSchedulePlans,
  type GeneratedSchedulePlan,
  type SchedulerSection,
} from "../api/scheduler"
import "../styles/planificador.css"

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
      rating: "4.8",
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
    const agendaEvents = currentScheduleBlocks.map((block) => {
      const startTime = block.time.split("–")[0]
      const date = nextScheduleDate(block.col, startTime)
      return {
        academicEventId: null,
        title: `${block.name} · ${block.time}`,
        description: block.detail,
        startDate: date,
        endDate: date,
        category: "CURSADA",
        color: block.color,
      }
    })
    const createdEvents: AgendaEvent[] = []

    try {
      for (const event of agendaEvents) {
        createdEvents.push(await addAgendaEvent(event))
      }

      const previousIds = JSON.parse(localStorage.getItem("official_plan_agenda_ids") || "[]") as number[]
      await Promise.all(previousIds.map((id) => deleteAgendaEvent(id).catch(() => undefined)))

      localStorage.setItem("official_plan_agenda_ids", JSON.stringify(createdEvents.map((event) => event.id)))
      localStorage.setItem("agenda_events", JSON.stringify(createdEvents))
      localStorage.setItem("official_plan_name", currentPlan.name)
      window.dispatchEvent(new CustomEvent("agenda-updated", { detail: createdEvents }))

      setSaved(true)
      showToast("¡Plan guardado en tu agenda!")
    } catch (error) {
      await Promise.all(createdEvents.map((event) => deleteAgendaEvent(event.id).catch(() => undefined)))
      showToast(
        error instanceof Error ? error.message : "No se pudo guardar el plan en tu agenda.",
        "error",
      )
    } finally {
      setSavingPlan(false)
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

      setRestrictionError(`La franja ya se encuentra cubierta`)
    } else {
      setRestrictionError(null)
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

  // Al agregar a favoritos, la cátedra seleccionada se registra automáticamente como preferencia de comisión
  const toggleFavorite = (chairName: string) => {
    setFavorites((prev) => {
      const isFav = prev.includes(chairName)
      const newFavs = isFav ? prev.filter((item) => item !== chairName) : [...prev, chairName]

      const matchedChair = chairs.find((c) => c.chair === chairName)
      if (matchedChair) {
        setPreferredCommissions((prevPrefs) => {
          const updated = { ...prevPrefs }
          if (!isFav) {
            updated[matchedChair.subject] = matchedChair.chair
          } else {
            if (updated[matchedChair.subject] === matchedChair.chair) {
              delete updated[matchedChair.subject]
            }
          }
          return updated
        })
      }
      return newFavs
    })
  }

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
          {/* Botón Compartir (Deshabilitado) */}
          <button
            type="button"
            disabled
            style={{
              display: "inline-flex",
              alignItems: "center",
              gap: "6px",
              height: "40px",
              padding: "0 14px",
              borderRadius: "8px",
              border: "1px solid #e5e7eb",
              background: "#f9fafb",
              color: "#9ca3af",
              fontSize: "13px",
              fontWeight: 500,
              cursor: "not-allowed",
            }}
          >
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="#9ca3af" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <circle cx="18" cy="5" r="3" />
              <circle cx="6" cy="12" r="3" />
              <circle cx="18" cy="19" r="3" />
              <line x1="8.59" y1="13.51" x2="15.42" y2="17.49" />
              <line x1="15.41" y1="6.51" x2="8.59" y2="10.49" />
            </svg>
            <span>Compartir</span>
            <span style={{ fontSize: "10px", color: "#6b7280", background: "#f3f4f6", padding: "2px 6px", borderRadius: "4px", fontWeight: 600 }}>
              Próximamente
            </span>
          </button>

          {/* Botón Exportar (Deshabilitado) */}
          <button
            type="button"
            disabled
            style={{
              display: "inline-flex",
              alignItems: "center",
              gap: "6px",
              height: "40px",
              padding: "0 14px",
              borderRadius: "8px",
              border: "1px solid #e5e7eb",
              background: "#f9fafb",
              color: "#9ca3af",
              fontSize: "13px",
              fontWeight: 500,
              cursor: "not-allowed",
            }}
          >
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="#9ca3af" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
              <polyline points="7 10 12 15 17 10" />
              <line x1="12" y1="15" x2="12" y2="3" />
            </svg>
            <span>Exportar</span>
            <span style={{ fontSize: "10px", color: "#6b7280", background: "#f3f4f6", padding: "2px 6px", borderRadius: "4px", fontWeight: 600 }}>
              Próximamente
            </span>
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