import { useState, useEffect, useCallback } from "react"
import { Link } from "react-router-dom"
import { fetchCurrentUser } from "../api/auth"
import { addAgendaEvent, deleteAgendaEvent, type AgendaEvent } from "../api/agenda"
import { useAutoDismiss } from "../hooks/useAutoDismiss"
import AcademicOffer from "../components/planificador/AcademicOffer"
import RestrictionsDrawer from "../components/planificador/RestrictionsDrawer"
import ScheduleCalendar from "../components/planificador/ScheduleCalendar"
import { fetchAcademicStatus } from "../api/academic"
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

const DEFAULT_RESTRICTIONS: AppliedRestrictions = {
  targetSubjectsCount: 0,
  preferredCommissions: {},
  modality: "",
  preferredCampus: null,
  blockedDays: [],
  timeRestrictions: [],
}

interface PersistedSchedulerState {
  appliedRestrictions: AppliedRestrictions
  favorites: string[]
  selectedPlanType: GeneratedSchedulePlan["planType"]
  option: number
}

const SCHEDULER_STORAGE_PREFIX = "fiuba_scheduler_state_"

function parsePersistedState(raw: string | null): PersistedSchedulerState | null {
  if (!raw) return null
  try {
    const parsed = JSON.parse(raw)
    if (!parsed || typeof parsed !== "object") return null
    const ar = parsed.appliedRestrictions
    return {
      appliedRestrictions: {
        targetSubjectsCount: typeof ar?.targetSubjectsCount === "number" ? ar.targetSubjectsCount : DEFAULT_RESTRICTIONS.targetSubjectsCount,
        preferredCommissions: ar?.preferredCommissions && typeof ar.preferredCommissions === "object" ? ar.preferredCommissions : {},
        modality: typeof ar?.modality === "string" ? ar.modality : DEFAULT_RESTRICTIONS.modality,
        preferredCampus: ar?.preferredCampus ?? null,
        blockedDays: Array.isArray(ar?.blockedDays) ? ar.blockedDays : [],
        timeRestrictions: Array.isArray(ar?.timeRestrictions) ? ar.timeRestrictions : [],
      },
      favorites: Array.isArray(parsed.favorites) ? parsed.favorites : [],
      selectedPlanType:
        parsed.selectedPlanType === "EQUILIBRADO" ||
        parsed.selectedPlanType === "COMPACTO" ||
        parsed.selectedPlanType === "FLEXIBLE"
          ? parsed.selectedPlanType
          : "EQUILIBRADO",
      option: typeof parsed.option === "number" && parsed.option >= 0 ? parsed.option : 0,
    }
  } catch {
    return null
  }
}

export default function Planificador() {
  const [initialState] = useState<PersistedSchedulerState | null>(() => {
    try {
      const lastUser = localStorage.getItem("fiuba_scheduler_last_user")
      if (lastUser) {
        return parsePersistedState(localStorage.getItem(`${SCHEDULER_STORAGE_PREFIX}${lastUser}`))
      }
      return null
    } catch {
      return null
    }
  })

  const [storageKey, setStorageKey] = useState<string | null>(() => {
    try {
      const lastUser = localStorage.getItem("fiuba_scheduler_last_user")
      return lastUser ? `${SCHEDULER_STORAGE_PREFIX}${lastUser}` : null
    } catch {
      return null
    }
  })

  const [option, setOption] = useState<number>(initialState?.option ?? 0)
  const [saved, setSaved] = useState(false)
  const [restrictionsOpen, setRestrictionsOpen] = useState(false)
  const [showAllOffer, setShowAllOffer] = useState(false)
  const [loading, setLoading] = useState(false)
  const [loadingOffer, setLoadingOffer] = useState(true)
  const [hasPlanSelected, setHasPlanSelected] = useState(false)
  const [offerError, setOfferError] = useState<string | null>(null)
  const [savingPlan, setSavingPlan] = useState(false)

  const [toastMessage, setToastMessage] = useAutoDismiss<{ type: "success" | "error"; text: string } | null>(null)

  const [favorites, setFavorites] = useState<string[]>(initialState?.favorites ?? [])
  const [selectedPlanType, setSelectedPlanType] = useState<GeneratedSchedulePlan["planType"]>(
    initialState?.selectedPlanType ?? "EQUILIBRADO",
  )
  const [appliedRestrictions, setAppliedRestrictions] = useState<AppliedRestrictions>(
    initialState?.appliedRestrictions ?? DEFAULT_RESTRICTIONS,
  )

  const [draftTargetSubjectsCount, setDraftTargetSubjectsCount] = useState<number>(
    (initialState?.appliedRestrictions ?? DEFAULT_RESTRICTIONS).targetSubjectsCount,
  )
  const [draftPreferredCommissions, setDraftPreferredCommissions] = useState<Record<string, string>>(
    (initialState?.appliedRestrictions ?? DEFAULT_RESTRICTIONS).preferredCommissions,
  )
  const [draftModality, setDraftModality] = useState(
    (initialState?.appliedRestrictions ?? DEFAULT_RESTRICTIONS).modality,
  )
  const [draftPreferredCampus, setDraftPreferredCampus] = useState<CampusPreference>(
    (initialState?.appliedRestrictions ?? DEFAULT_RESTRICTIONS).preferredCampus,
  )
  const [draftBlockedDays, setDraftBlockedDays] = useState<string[]>(
    (initialState?.appliedRestrictions ?? DEFAULT_RESTRICTIONS).blockedDays,
  )
  const [draftTimeRestrictions, setDraftTimeRestrictions] = useState<TimeRestriction[]>(
    (initialState?.appliedRestrictions ?? DEFAULT_RESTRICTIONS).timeRestrictions,
  )

  const [selectedSubjectConfig, setSelectedSubjectConfig] = useState<string | null>(null)
  const [selectedDayConfig, setSelectedDayConfig] = useState<string | null>(null)
  const [newFrom, setNewFrom] = useState("07:00")
  const [newTo, setNewTo] = useState("12:00")
  const [restrictionError, setRestrictionError] = useAutoDismiss<string | null>(null)

  const [availableSections, setAvailableSections] = useState<SchedulerSection[]>([])
  const [chairs, setChairs] = useState<Chair[]>([])
  const [subjectGroups, setSubjectGroups] = useState<SubjectGroup[]>([])
  const [plans, setPlans] = useState<PlanMetric[]>([])
  const [totalOptionsFound, setTotalOptionsFound] = useState<number>(0)
  const [scheduleSets, setScheduleSets] = useState<ScheduleBlock[][]>([])

  const showToast = (text: string, type: "success" | "error" = "success") => {
    setToastMessage({ text, type })
  }

  const processSections = (sections: SchedulerSection[]) => {
    // Mapeo unificado de colores por materia sobre toda la oferta recibida
    const processed = sections.map((section) => {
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
    if (loadingOffer || !hasPlanSelected) return
    const validSubjects = new Set(subjectGroups.map((g) => g.subjectName))
    const validSectionIds = new Set(availableSections.map((s) => s.id))
    const maxCount = Math.min(6, subjectGroups.length)

    setFavorites((prev) => {
      const filtered = prev.filter((id) => validSectionIds.has(id))
      return filtered.length === prev.length ? prev : filtered
    })
    setAppliedRestrictions((prev) => {
      const nextCount = prev.targetSubjectsCount > maxCount ? maxCount : prev.targetSubjectsCount
      const nextCommissions = Object.fromEntries(
        Object.entries(prev.preferredCommissions).filter(([subject]) => validSubjects.has(subject)),
      )
      if (
        nextCount === prev.targetSubjectsCount &&
        Object.keys(nextCommissions).length === Object.keys(prev.preferredCommissions).length
      ) {
        return prev
      }
      return {
        ...prev,
        targetSubjectsCount: nextCount,
        preferredCommissions: nextCommissions,
      }
    })
    setDraftTargetSubjectsCount((prev) => (prev > maxCount ? maxCount : prev))
    setDraftPreferredCommissions((prev) => {
      const next = Object.fromEntries(Object.entries(prev).filter(([subject]) => validSubjects.has(subject)))
      return Object.keys(next).length === Object.keys(prev).length ? prev : next
    })
  }, [loadingOffer, hasPlanSelected, subjectGroups, availableSections, storageKey])

  useEffect(() => {
    let cancelled = false
    fetchCurrentUser()
      .then((user) => {
        if (cancelled || !user) return
        const userKey = user.email || user.googleId
        if (!userKey) return
        const nextStorageKey = `${SCHEDULER_STORAGE_PREFIX}${userKey}`
        try {
          localStorage.setItem("fiuba_scheduler_last_user", userKey)
          if (nextStorageKey !== storageKey) {
            const savedState = parsePersistedState(localStorage.getItem(nextStorageKey))
            setStorageKey(nextStorageKey)
            if (savedState) {
              setAppliedRestrictions(savedState.appliedRestrictions)
              setDraftTargetSubjectsCount(savedState.appliedRestrictions.targetSubjectsCount)
              setDraftPreferredCommissions(savedState.appliedRestrictions.preferredCommissions)
              setDraftModality(savedState.appliedRestrictions.modality)
              setDraftPreferredCampus(savedState.appliedRestrictions.preferredCampus)
              setDraftBlockedDays(savedState.appliedRestrictions.blockedDays)
              setDraftTimeRestrictions(savedState.appliedRestrictions.timeRestrictions)
              setFavorites(savedState.favorites)
              setSelectedPlanType(savedState.selectedPlanType)
              setOption(savedState.option)
            } else {
              setAppliedRestrictions(DEFAULT_RESTRICTIONS)
              setDraftTargetSubjectsCount(DEFAULT_RESTRICTIONS.targetSubjectsCount)
              setDraftPreferredCommissions(DEFAULT_RESTRICTIONS.preferredCommissions)
              setDraftModality(DEFAULT_RESTRICTIONS.modality)
              setDraftPreferredCampus(DEFAULT_RESTRICTIONS.preferredCampus)
              setDraftBlockedDays(DEFAULT_RESTRICTIONS.blockedDays)
              setDraftTimeRestrictions(DEFAULT_RESTRICTIONS.timeRestrictions)
              setFavorites([])
              setSelectedPlanType("EQUILIBRADO")
              setOption(0)
            }
          }
        } catch {
          // Ignorar errores de acceso a localStorage
        }
      })
      .catch(() => undefined)

    return () => {
      cancelled = true
    }
  }, [storageKey])

  useEffect(() => {
    let cancelled = false

    // Helpers para normalizar texto y código
    const cleanCode = (code: string) => (code || "").replace(/[^a-zA-Z0-9]/g, "").toUpperCase()
    const plain = (text: string) =>
      (text || "").normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase().trim()

    Promise.all([fetchSchedulerSections(), fetchAcademicStatus()])
      .then(([sections, status]) => {
        if (cancelled) return

        if (!status.planCode || !status.catalogAvailable) {
          setHasPlanSelected(false)
          processSections([])
          return
        }

        setHasPlanSelected(true)

        // Obtener materias habilitadas (eligible === true) desde Situación Académica
        const eligibleSubjects = (status.subjects || []).filter((s) => s.eligible)

        // Conjunto de códigos habilitados (ej: '75.43', '7543' y '43')
        const eligibleCodes = new Set(
          eligibleSubjects.flatMap((s) => [
            cleanCode(s.code),
            cleanCode(s.code.split(".").pop() || s.code),
          ]),
        )

        // Conjunto de nombres de materias habilitadas
        const eligibleNames = new Set(eligibleSubjects.map((s) => plain(s.name)))

        // Filtrar comisiones por coincidencia de código O nombre
        const userSections = sections.filter((section) => {
          const secCode = cleanCode(section.subjectCode)
          const secName = plain(section.subjectName)

          return eligibleCodes.has(secCode) || eligibleNames.has(secName)
        })

        // Procesar únicamente las comisiones de las materias habilitadas del alumno
        processSections(userSections)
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

  useEffect(() => {
    if (!storageKey) return
    try {
      const payload = JSON.stringify({
        appliedRestrictions,
        favorites,
        selectedPlanType,
        option,
      })
      localStorage.setItem(storageKey, payload)
    } catch {
      // Ignorar errores de acceso a localStorage
    }
  }, [storageKey, appliedRestrictions, favorites, selectedPlanType, option])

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

      if (targetSubjectsCount <= 0) {
        setPlans([])
        setTotalOptionsFound(0)
        setScheduleSets([])
        return
      }

      const modalityByLabel = {
        Presencial: "PRESENCIAL",
        Híbrida: "HIBRIDO",
        Virtual: "VIRTUAL",
      } as const
      const preferredModality =
        modalityByLabel[modality as keyof typeof modalityByLabel] ?? null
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
          preferredModality,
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
      setOption((prev) => (prev < mappedPlans.length ? prev : 0))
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
      const isAlreadyCovered = overlapping.some((tr) => {
        const existStart = timeToMinutes(tr.from)
        const existEnd = timeToMinutes(tr.to)
        return existStart <= startMins && existEnd >= endMins
      })

      if (isAlreadyCovered) {
        setRestrictionError("La franja ya se encuentra cubierta")
        return
      }

      setRestrictionError(null)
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
    setFavorites(
      chairs
        .filter((chair) => draftPreferredCommissions[chair.subject] === chair.chair)
        .map((chair) => chair.id),
    )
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
            disabled={savingPlan || !hasPlanSelected || plans.length === 0}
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
        toastMessage.type === "error" ? (
          <p
            className="inline-error-message"
            role="alert"
            style={{ marginBottom: "20px" }}
          >
            {toastMessage.text}
          </p>
        ) : (
          <p
            className="toast-notification toast-notification--success"
            role="status"
            style={{ marginBottom: "20px" }}
          >
            {toastMessage.text}
          </p>
        )
      )}

      {/* Hasta saber si el usuario tiene plan no se muestra nada, para no mostrar la estructura un instante */}
      {loadingOffer ? null : !offerError && !hasPlanSelected ? (
        <section className="academic-picker card" role="status">
          <div className="academic-head" style={{ marginBottom: 0, alignItems: "center" }}>
            <div>
              <p className="eyebrow">SITUACIÓN ACADÉMICA</p>
              <h2>Seleccioná un plan de estudios</h2>
              <span>
                Para ver tus materias habilitadas para cursar y generar alternativas de horarios, primero seleccioná tu plan de estudios en Situación académica.
              </span>
            </div>
            <div>
              <Link to="/situacion-academica" className="button" style={{ textDecoration: "none" }}>
                Ir a Situación académica
              </Link>
            </div>
          </div>
        </section>
      ) : (
        <>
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
      )}
    </>
  )
}