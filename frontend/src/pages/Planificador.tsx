import { useState, useEffect, useCallback } from "react"
import { addAgendaEvent, deleteAgendaEvent, type AgendaEvent } from "../api/agenda"
import AcademicOffer from "../components/planificador/AcademicOffer"
import RestrictionsDrawer from "../components/planificador/RestrictionsDrawer"
import ScheduleCalendar from "../components/planificador/ScheduleCalendar"
import { ENABLED_SUBJECT_CODES } from "../components/planificador/constants"
import { dayCodeFor, dayToCol, getSubjectColor, minutesToTime, semesterScheduleDates, timeFromApiNumber, timeToApiNumber, timeToMinutes, timeToRow } from "../components/planificador/utils"
import type { CampusPreference, Chair, PlanMetric, ScheduleBlock, SubjectGroup, TimeRestriction } from "../components/planificador/types"
import {
  fetchSchedulerSections,
  generateSchedulePlans,
  type GeneratedSchedulePlan,
  type SchedulerSection,
} from "../api/scheduler"
import "../styles/planificador.css"

interface AppliedRestrictions {
  targetSubjectsCount: number
  preferredCommissions: Record<string, string>
  modality: string
  preferredCampus: CampusPreference
  blockedDays: string[]
  timeRestrictions: TimeRestriction[]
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

  const [toastMessage, setToastMessage] = useState<{ type: "success" | "error"; text: string } | null>(null)

  const [favorites, setFavorites] = useState<string[]>([])
  const [selectedPlanType, setSelectedPlanType] = useState<GeneratedSchedulePlan["planType"]>("EQUILIBRADO")
  const [appliedRestrictions, setAppliedRestrictions] = useState<AppliedRestrictions>({
    targetSubjectsCount: 4,
    preferredCommissions: {},
    modality: "Híbrida",
    preferredCampus: null,
    blockedDays: ["Sábado"],
    timeRestrictions: [{ id: "1", day: "Martes", from: "15:00", to: "21:00" }],
  })

  const [draftTargetSubjectsCount, setDraftTargetSubjectsCount] = useState<number>(4)
  const [draftPreferredCommissions, setDraftPreferredCommissions] = useState<Record<string, string>>({})
  const [draftModality, setDraftModality] = useState("Híbrida")
  const [draftPreferredCampus, setDraftPreferredCampus] = useState<CampusPreference>(null)
  const [draftBlockedDays, setDraftBlockedDays] = useState<string[]>(["Sábado"])
  const [draftTimeRestrictions, setDraftTimeRestrictions] = useState<TimeRestriction[]>([
    { id: "1", day: "Martes", from: "15:00", to: "21:00" },
  ])

  const [selectedSubjectConfig, setSelectedSubjectConfig] = useState<string | null>(null)
  const [selectedDayConfig, setSelectedDayConfig] = useState<string | null>(null)
  const [newFrom, setNewFrom] = useState("07:00")
  const [newTo, setNewTo] = useState("12:00")
  const [restrictionError, setRestrictionError] = useState<string | null>(null)

  const [availableSections, setAvailableSections] = useState<SchedulerSection[]>([])
  const [chairs, setChairs] = useState<Chair[]>([])
  const [subjectGroups, setSubjectGroups] = useState<SubjectGroup[]>([])
  const [plans, setPlans] = useState<PlanMetric[]>([])
  const [totalOptionsFound, setTotalOptionsFound] = useState<number>(0)
  const [scheduleSets, setScheduleSets] = useState<ScheduleBlock[][]>([])

  const showToast = (text: string, type: "success" | "error" = "success") => {
    setToastMessage({ text, type })
    setTimeout(() => setToastMessage(null), 4000)
  }

  const processSections = (sections: SchedulerSection[]) => {
    const enabledSections = sections.filter((section) => ENABLED_SUBJECT_CODES.has(section.subjectCode))
    
    // Mapeo unificado de colores por materia
    const processed = enabledSections.map((section) => {
      const colorCode = getSubjectColor(section.subjectName, section.subjectCode, section.colorCode)
      return {
        ...section,
        colorCode,
      }
    })

    setAvailableSections(processed)

    setChairs(
      processed.map((section) => ({
        id: section.id,
        subject: section.subjectName,
        subjectCode: section.subjectCode,
        chair: section.professor,
        sectionCode: section.sectionCode,
        schedule: section.scheduleSummary,
        schedules: section.schedules,
        colorCode: section.colorCode,
        rating: "4.8",
      }))
    )

    const groupsMap = new Map<string, SubjectGroup>()
    processed.forEach((section) => {
      if (!groupsMap.has(section.subjectName)) {
        groupsMap.set(section.subjectName, {
          subjectCode: section.subjectCode,
          subjectName: section.subjectName,
          commissions: [],
        })
      }
      groupsMap.get(section.subjectName)!.commissions.push({
        id: section.id,
        sectionCode: section.sectionCode,
        professor: section.professor,
        scheduleSummary: section.scheduleSummary,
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

  const fetchSchedules = useCallback(async () => {
    setLoading(true)
    try {
      if (availableSections.length === 0) {
        setPlans([])
        setTotalOptionsFound(0)
        setScheduleSets([])
        return
      }

      const {
        targetSubjectsCount,
        preferredCommissions,
        modality,
        preferredCampus,
        blockedDays,
        timeRestrictions,
      } = appliedRestrictions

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
          preferredCampus,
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
        name: `${planNames[plan.planType]} ${index + 1}`,
        label: index === 0 ? "RECOMENDADO" : `OPCIÓN ${index + 1}`,
        hours: `${plan.totalWeeklyHours} h`,
        days: `${plan.totalDays} días`,
        score: plan.score.toFixed(0),
        description: `${plan.sections.length} materias · combinación sin superposiciones.`,
      }))
      const mappedScheduleSets: ScheduleBlock[][] = data.plans.map((plan) =>
        plan.sections.flatMap((section) => {
          const source = sectionsById.get(section.id)
          const sortedSchedules = [...section.schedules].sort((a, b) => {
            const colDiff = dayToCol(a.day) - dayToCol(b.day)
            if (colDiff !== 0) return colDiff
            return a.startTime - b.startTime
          })
          const mergedSchedules: typeof sortedSchedules = []
          for (const sched of sortedSchedules) {
            const prev = mergedSchedules[mergedSchedules.length - 1]
            if (prev && prev.day === sched.day && prev.endTime >= sched.startTime) {
              prev.endTime = Math.max(prev.endTime, sched.endTime)
            } else {
              mergedSchedules.push({ ...sched })
            }
          }
          return mergedSchedules.map((schedule) => {
            const startTime = timeFromApiNumber(schedule.startTime)
            const endTime = timeFromApiNumber(schedule.endTime)
            return {
              row: timeToRow(startTime),
              col: dayToCol(schedule.day),
              startTime,
              endTime,
              name: source?.subjectName || section.subjectCode,
              detail: `${section.professor || source?.professor || "Docente"} · ${source?.campus || "Sede"}`,
              time: `${startTime}–${endTime}`,
              color: source?.colorCode || "green",
            }
          })
        }),
      )

      setPlans(mappedPlans)
      setTotalOptionsFound(data.totalOptionsFound)
      setScheduleSets(mappedScheduleSets)
      setOption(0)
      if (data.plans.length === 0) {
        showToast("No se encontraron combinaciones con estas restricciones.", "error")
      }
    } catch (error) {
      setPlans([])
      setTotalOptionsFound(0)
      setScheduleSets([])
      showToast(
        error instanceof Error ? error.message : "No se pudieron generar planes desde la oferta disponible.",
        "error",
      )
    } finally {
      setLoading(false)
    }
  }, [availableSections, appliedRestrictions, selectedPlanType])

  useEffect(() => {
    fetchSchedules()
  }, [fetchSchedules])

  const handleSaveSelectedPlan = async () => {
    const currentPlan = plans[option]
    const currentScheduleBlocks = scheduleSets[option] || []
    if (!currentPlan) return

    const colorHexMap: Record<string, string> = {
      purple: "#7c3aed",
      green: "#16a34a",
      blue: "#2563eb",
      orange: "#ea580c",
      teal: "#0d9488",
      rose: "#e11d48",
    }

    setSavingPlan(true)
    const agendaEvents = currentScheduleBlocks.flatMap((block) => {
      const dates = semesterScheduleDates(block.col)
      const resolvedColor = colorHexMap[block.color] || block.color
      return dates.map((date) => ({
        academicEventId: null,
        title: `${block.name} · ${block.time}`,
        description: block.detail,
        startDate: date,
        endDate: date,
        category: "CURSADA",
        color: resolvedColor,
      }))
    })
    const createdEvents: AgendaEvent[] = []

    try {
      const batchSize = 10
      for (let i = 0; i < agendaEvents.length; i += batchSize) {
        const batch = agendaEvents.slice(i, i + batchSize)
        const batchCreated = await Promise.all(batch.map((event) => addAgendaEvent(event)))
        createdEvents.push(...batchCreated)
      }

      const previousIds = JSON.parse(localStorage.getItem("official_plan_agenda_ids") || "[]") as number[]
      for (let i = 0; i < previousIds.length; i += batchSize) {
        const batchIds = previousIds.slice(i, i + batchSize)
        await Promise.all(batchIds.map((id) => deleteAgendaEvent(id).catch(() => undefined)))
      }

      localStorage.setItem("official_plan_agenda_ids", JSON.stringify(createdEvents.map((event) => event.id)))
      localStorage.setItem("agenda_events", JSON.stringify(createdEvents))
      localStorage.setItem("official_plan_name", currentPlan.name)
      window.dispatchEvent(new CustomEvent("agenda-updated", { detail: createdEvents }))

      setSaved(true)
      showToast("¡Plan guardado en tu agenda por todo el cuatrimestre!")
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
    setDraftTargetSubjectsCount(appliedRestrictions.targetSubjectsCount)
    setDraftPreferredCommissions({ ...appliedRestrictions.preferredCommissions })
    setDraftModality(appliedRestrictions.modality)
    setDraftPreferredCampus(appliedRestrictions.preferredCampus)
    setDraftBlockedDays([...appliedRestrictions.blockedDays])
    setDraftTimeRestrictions(appliedRestrictions.timeRestrictions.map((tr) => ({ ...tr })))
    setSelectedSubjectConfig(null)
    setSelectedDayConfig(null)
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

    const existingForDay = draftTimeRestrictions.filter((tr) => tr.day === day)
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
      const remainingRestrictions = draftTimeRestrictions.filter((tr) => !overlappingIds.has(tr.id))

      const mergedRestriction: TimeRestriction = {
        id: Date.now().toString(),
        day,
        from: mergedFrom,
        to: mergedTo,
      }

      setDraftTimeRestrictions([...remainingRestrictions, mergedRestriction])
      setRestrictionError(`La franja ya se encuentra cubierta`)
    } else {
      setRestrictionError(null)
      const newRestriction: TimeRestriction = {
        id: Date.now().toString(),
        day,
        from: newFrom,
        to: newTo,
      }
      setDraftTimeRestrictions([...draftTimeRestrictions, newRestriction])
    }
  }

  const handleRemoveTimeRestriction = (id: string) => {
    setDraftTimeRestrictions(draftTimeRestrictions.filter((tr) => tr.id !== id))
    setRestrictionError(null)
  }

  const handleApplyRestrictions = () => {
    setRestrictionError(null)
    setRestrictionsOpen(false)
    setAppliedRestrictions({
      targetSubjectsCount: draftTargetSubjectsCount,
      preferredCommissions: draftPreferredCommissions,
      modality: draftModality,
      preferredCampus: draftPreferredCampus,
      blockedDays: draftBlockedDays,
      timeRestrictions: draftTimeRestrictions,
    })
    showToast("Restricciones aplicadas. Recalculando alternativas...")
  }

  const toggleFavorite = (chair: Chair) => {
    setFavorites((prev) => {
      const isFav = prev.includes(chair.id)
      const sameSubjectIds = new Set(
        chairs.filter((item) => item.subject === chair.subject).map((item) => item.id)
      )
      const filteredPrev = prev.filter((id) => !sameSubjectIds.has(id))
      const newFavs = isFav ? filteredPrev : [...filteredPrev, chair.id]

      setAppliedRestrictions((prevRestrictions) => {
        const updatedCommissions = { ...prevRestrictions.preferredCommissions }
        if (!isFav) {
          updatedCommissions[chair.subject] = chair.chair
        } else if (updatedCommissions[chair.subject] === chair.chair) {
          delete updatedCommissions[chair.subject]
        }
        return {
          ...prevRestrictions,
          preferredCommissions: updatedCommissions,
        }
      })

      return newFavs
    })
  }

  return (
    <>
      <section className="page-title compact">
        <div>
          <p className="eyebrow">1ER CUATRIMESTRE 2026</p>
          <h1>Planificador inteligente</h1>
          <p>Alternativas compatibles con tus horarios y preferencias.</p>
        </div>

        <div className="action-group">
          <button type="button" className="action-btn-disabled" disabled>
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="#9ca3af" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <circle cx="18" cy="5" r="3" />
              <circle cx="6" cy="12" r="3" />
              <circle cx="18" cy="19" r="3" />
              <line x1="8.59" y1="13.51" x2="15.42" y2="17.49" />
              <line x1="15.41" y1="6.51" x2="8.59" y2="10.49" />
            </svg>
            <span>Compartir</span>
            <span className="soon-badge">Próximamente</span>
          </button>

          <button type="button" className="action-btn-disabled" disabled>
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="#9ca3af" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
              <polyline points="7 10 12 15 17 10" />
              <line x1="12" y1="15" x2="12" y2="3" />
            </svg>
            <span>Exportar</span>
            <span className="soon-badge">Próximamente</span>
          </button>

          <button
            type="button"
            className="button save-plan-btn"
            onClick={handleSaveSelectedPlan}
            disabled={savingPlan}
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
        totalOptionsFound={totalOptionsFound}
        scheduleSets={scheduleSets}
        option={option}
        loading={loading}
        selectedPlanType={selectedPlanType}
        onSelectOption={setOption}
        onSelectPlanType={setSelectedPlanType}
        onOpenRestrictions={handleOpenRestrictions}
        targetSubjectsCount={appliedRestrictions.targetSubjectsCount}
        blockedDayCount={appliedRestrictions.blockedDays.length}
        timeRestrictionCount={appliedRestrictions.timeRestrictions.length}
        modality={appliedRestrictions.modality}
      />

      <RestrictionsDrawer
        open={restrictionsOpen}
        targetSubjectsCount={draftTargetSubjectsCount}
        setTargetSubjectsCount={setDraftTargetSubjectsCount}
        preferredCommissions={draftPreferredCommissions}
        setPreferredCommissions={setDraftPreferredCommissions}
        selectedSubjectConfig={selectedSubjectConfig}
        setSelectedSubjectConfig={setSelectedSubjectConfig}
        subjectGroups={subjectGroups}
        modality={draftModality}
        setModality={setDraftModality}
        preferredCampus={draftPreferredCampus}
        setPreferredCampus={setDraftPreferredCampus}
        blockedDays={draftBlockedDays}
        setBlockedDays={setDraftBlockedDays}
        timeRestrictions={draftTimeRestrictions}
        setTimeRestrictions={setDraftTimeRestrictions}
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