import PageHeading from '../components/PageHeading';
import { useState, useEffect, useCallback, useRef } from "react"
import { Link } from "react-router-dom"
import { fetchCurrentUser, getCachedCurrentUser } from "../api/auth"
import { replaceSchedulePlan } from "../api/agenda"
import { useAutoDismiss } from "../hooks/useAutoDismiss"
import RestrictionsDrawer from "../components/planificador/RestrictionsDrawer"
import ScheduleCalendar from "../components/planificador/ScheduleCalendar"
import { fetchAcademicStatus } from "../api/academic"
import { dayCodeFor, dayToCol, getSubjectColor, minutesToTime, semesterScheduleDates, timeFromApiNumber, timeToApiNumber, timeToMinutes, timeToRow } from "../components/planificador/utils"
import type { CampusPreference, Chair, PlanMetric, ScheduleBlock, SubjectGroup, SubjectMode, TimeRestriction } from "../components/planificador/types"
import { MAX_TARGET_SUBJECTS } from "../components/planificador/constants"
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
  /** Estado por código de materia; las ausentes son opcionales. */
  subjectModes: Record<string, SubjectMode>
  preferredCampus: CampusPreference
  blockedDays: string[]
  timeRestrictions: TimeRestriction[]
}

const DEFAULT_RESTRICTIONS: AppliedRestrictions = {
  targetSubjectsCount: 0,
  preferredCommissions: {},
  subjectModes: {},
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

function parseSubjectModes(raw: unknown): Record<string, SubjectMode> {
  if (!raw || typeof raw !== "object") return {}
  return Object.fromEntries(
    Object.entries(raw as Record<string, unknown>).filter(
      (entry): entry is [string, SubjectMode] => entry[1] === "required" || entry[1] === "excluded",
    ),
  )
}

function countModes(modes: Record<string, SubjectMode>, mode: SubjectMode) {
  return Object.values(modes).filter((value) => value === mode).length
}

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
        subjectModes: parseSubjectModes(ar?.subjectModes),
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
  const [loading, setLoading] = useState(false)
  const [loadingOffer, setLoadingOffer] = useState(true)
  const [hasPlanSelected, setHasPlanSelected] = useState(false)
  const [offerError, setOfferError] = useState<string | null>(null)
  const [savingPlan, setSavingPlan] = useState(false)
  const [topSaveVisible, setTopSaveVisible] = useState(true)
  const topSaveRef = useRef<HTMLDivElement>(null)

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
  const [draftSubjectModes, setDraftSubjectModes] = useState<Record<string, SubjectMode>>(
    (initialState?.appliedRestrictions ?? DEFAULT_RESTRICTIONS).subjectModes,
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

  const processSections = useCallback((sections: SchedulerSection[]) => {
    // Mapeo unificado de colores por materia sobre toda la oferta recibida
    const processed = sections.map((section) => {
      const colorCode = getSubjectColor(section.subjectName, section.subjectCode, section.colorCode)
      return {
        ...section,
        colorCode,
      }
    })

    const nextChairs: Chair[] = processed.map((section) => ({
      id: section.id,
      subject: section.subjectName,
      subjectCode: section.subjectCode,
      chair: section.professor,
      sectionCode: section.sectionCode,
      schedule: section.scheduleSummary,
      schedules: section.schedules,
      colorCode: section.colorCode,
    }))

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
    const nextGroups = Array.from(groupsMap.values())

    setAvailableSections(processed)
    setChairs(nextChairs)
    setSubjectGroups(nextGroups)

    return { processed, nextGroups }
  }, [])

  useEffect(() => {
    let cancelled = false

    const cleanCode = (code: string) => (code || "").replace(/[^a-zA-Z0-9]/g, "").toUpperCase()
    const plain = (text: string) =>
      (text || "").normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase().trim()

    const cachedUser = getCachedCurrentUser()
    const userPromise = cachedUser
      ? Promise.resolve(cachedUser)
      : fetchCurrentUser().catch(() => null)

    Promise.all([userPromise, fetchSchedulerSections(), fetchAcademicStatus()])
      .then(([user, sections, status]) => {
        if (cancelled) return

        // Resolver estado persistido para el usuario actual sin disparar renders intermedios
        let resolvedState: PersistedSchedulerState = initialState ?? {
          appliedRestrictions: DEFAULT_RESTRICTIONS,
          favorites: [],
          selectedPlanType: "EQUILIBRADO",
          option: 0,
        }
        let userChanged = false

        if (user) {
          const userKey = user.email || user.googleId
          if (userKey) {
            const nextStorageKey = `${SCHEDULER_STORAGE_PREFIX}${userKey}`
            try {
              localStorage.setItem("fiuba_scheduler_last_user", userKey)
              if (nextStorageKey !== storageKey) {
                userChanged = true
                setStorageKey(nextStorageKey)
                const savedState = parsePersistedState(localStorage.getItem(nextStorageKey))
                resolvedState = savedState ?? {
                  appliedRestrictions: DEFAULT_RESTRICTIONS,
                  favorites: [],
                  selectedPlanType: "EQUILIBRADO",
                  option: 0,
                }
              }
            } catch {
              // Ignorar errores de acceso a localStorage
            }
          }
        }

        if (!status.planCode || !status.catalogAvailable) {
          setHasPlanSelected(false)
          processSections([])
          if (userChanged) {
            setAppliedRestrictions(resolvedState.appliedRestrictions)
            setDraftTargetSubjectsCount(resolvedState.appliedRestrictions.targetSubjectsCount)
            setDraftPreferredCommissions(resolvedState.appliedRestrictions.preferredCommissions)
            setDraftSubjectModes(resolvedState.appliedRestrictions.subjectModes)
            setDraftPreferredCampus(resolvedState.appliedRestrictions.preferredCampus)
            setDraftBlockedDays(resolvedState.appliedRestrictions.blockedDays)
            setDraftTimeRestrictions(resolvedState.appliedRestrictions.timeRestrictions)
            setFavorites(resolvedState.favorites)
            setSelectedPlanType(resolvedState.selectedPlanType)
            setOption(resolvedState.option)
          }
          setLoadingOffer(false)
          return
        }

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

        const { processed, nextGroups } = processSections(userSections)

        const validSubjects = new Set(nextGroups.map((g) => g.subjectName))
        const validCodes = new Set(nextGroups.map((g) => g.subjectCode))
        const validSectionIds = new Set(processed.map((s) => s.id))

        const sanitizedFavorites = resolvedState.favorites.filter((id) => validSectionIds.has(id))
        const prevRestrictions = resolvedState.appliedRestrictions
        const sanitizedModes = Object.fromEntries(
          Object.entries(prevRestrictions.subjectModes).filter(([code]) => validCodes.has(code)),
        )
        const maxCount = Math.min(MAX_TARGET_SUBJECTS, nextGroups.length - countModes(sanitizedModes, "excluded"))
        const sanitizedCount = Math.max(
          0,
          Math.min(Math.max(prevRestrictions.targetSubjectsCount, countModes(sanitizedModes, "required")), maxCount),
        )
        const sanitizedCommissions = Object.fromEntries(
          Object.entries(prevRestrictions.preferredCommissions).filter(([subject]) =>
            validSubjects.has(subject),
          ),
        )
        const restrictionsChanged =
          userChanged ||
          sanitizedCount !== prevRestrictions.targetSubjectsCount ||
          Object.keys(sanitizedCommissions).length !==
            Object.keys(prevRestrictions.preferredCommissions).length ||
          Object.keys(sanitizedModes).length !== Object.keys(prevRestrictions.subjectModes).length

        if (restrictionsChanged) {
          const nextRestrictions: AppliedRestrictions = {
            ...prevRestrictions,
            targetSubjectsCount: sanitizedCount,
            preferredCommissions: sanitizedCommissions,
            subjectModes: sanitizedModes,
          }
          setAppliedRestrictions(nextRestrictions)
          setDraftTargetSubjectsCount(nextRestrictions.targetSubjectsCount)
          setDraftPreferredCommissions(nextRestrictions.preferredCommissions)
          setDraftSubjectModes(nextRestrictions.subjectModes)
          setDraftPreferredCampus(nextRestrictions.preferredCampus)
          setDraftBlockedDays(nextRestrictions.blockedDays)
          setDraftTimeRestrictions(nextRestrictions.timeRestrictions)
        }
        if (userChanged || sanitizedFavorites.length !== resolvedState.favorites.length) {
          setFavorites(sanitizedFavorites)
        }
        if (userChanged) {
          setSelectedPlanType(resolvedState.selectedPlanType)
          setOption(resolvedState.option)
        }

        setHasPlanSelected(true)
        setLoadingOffer(false)
      })
      .catch(() => {
        if (!cancelled) {
          setOfferError("No se pudo cargar la oferta académica desde el servidor.")
          setLoadingOffer(false)
        }
      })

    return () => {
      cancelled = true
    }
    // Solo se ejecuta al montar la página; initialState y storageKey iniciales se leen una vez
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [processSections])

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

  const fetchSchedules = useCallback(async (signal?: AbortSignal) => {
    if (loadingOffer || !hasPlanSelected) {
      return
    }
    if (availableSections.length === 0 || appliedRestrictions.targetSubjectsCount <= 0) {
      setPlans([])
      setTotalOptionsFound(0)
      setScheduleSets([])
      setLoading(false)
      return
    }

    setLoading(true)
    try {
      const {
        targetSubjectsCount,
        preferredCommissions,
        subjectModes,
        preferredCampus,
        blockedDays,
        timeRestrictions,
      } = appliedRestrictions

      // Las materias excluidas no se envían al motor; las obligatorias viajan como restricción dura
      const candidateSections = availableSections.filter(
        (section) => subjectModes[section.subjectCode] !== "excluded",
      )
      const requiredSubjectCodes = Object.entries(subjectModes)
        .filter(([, mode]) => mode === "required")
        .map(([code]) => code)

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
      const data = await generateSchedulePlans(
        {
          availableSections: candidateSections.map((section) => ({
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
            preferredModality: null,
            preferredProfessors,
            selectedPlanType,
            targetSubjectCount: targetSubjectsCount,
            requiredSubjectCodes,
            weights: null,
          },
        },
        signal,
      )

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
      if ((error instanceof DOMException && error.name === "AbortError") || signal?.aborted) {
        return
      }
      setPlans([])
      setTotalOptionsFound(0)
      setScheduleSets([])
      showToast(
        error instanceof Error ? error.message : "No se pudieron generar planes desde la oferta disponible.",
        "error",
      )
    } finally {
      if (!signal?.aborted) {
        setLoading(false)
      }
    }
  }, [loadingOffer, hasPlanSelected, availableSections, appliedRestrictions, selectedPlanType])

  useEffect(() => {
    const controller = new AbortController()
    fetchSchedules(controller.signal)
    return () => controller.abort()
  }, [fetchSchedules])

  useEffect(() => {
    const node = topSaveRef.current
    if (!node || typeof IntersectionObserver === "undefined") return
    const observer = new IntersectionObserver(
      ([entry]) => setTopSaveVisible(entry.isIntersecting),
      { threshold: 0.1 },
    )
    observer.observe(node)
    return () => observer.disconnect()
  }, [])

  useEffect(() => {
    setSaved(false)
  }, [option, selectedPlanType, appliedRestrictions])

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

    try {
      const createdEvents = await replaceSchedulePlan(agendaEvents)
      localStorage.removeItem("official_plan_agenda_ids")
      localStorage.setItem("agenda_events", JSON.stringify(createdEvents))
      localStorage.setItem("official_plan_name", currentPlan.name)
      window.dispatchEvent(new CustomEvent("agenda-updated", { detail: createdEvents }))

      setSaved(true)
      showToast("¡Plan guardado en tu agenda por todo el cuatrimestre!")
    } catch (error) {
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
    setDraftSubjectModes({ ...appliedRestrictions.subjectModes })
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
    const requiredCount = countModes(draftSubjectModes, "required")
    const availableCount = subjectGroups.length - countModes(draftSubjectModes, "excluded")
    const targetCount = Math.max(draftTargetSubjectsCount, requiredCount)
    if (targetCount > availableCount) {
      setRestrictionError(
        `Excluiste demasiadas materias: quedan ${availableCount} disponibles y querés cursar ${targetCount}.`,
      )
      return
    }
    setRestrictionError(null)
    setRestrictionsOpen(false)
    setAppliedRestrictions({
      targetSubjectsCount: targetCount,
      preferredCommissions: draftPreferredCommissions,
      subjectModes: draftSubjectModes,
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

  const canSavePlan = !savingPlan && hasPlanSelected && plans.length > 0
  const showFloatingSave = !topSaveVisible && !restrictionsOpen && hasPlanSelected && plans.length > 0

  const renderSaveButton = (className: string) => (
    <button
      type="button"
      className={className}
      onClick={handleSaveSelectedPlan}
      disabled={!canSavePlan}
      title={plans[option] ? `Guardar ${plans[option].name} en tu agenda` : "Guardar plan en tu agenda"}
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
  )

  return (
    <>
      <section className="page-title compact">
        <div>
          <PageHeading eyebrow="1ER CUATRIMESTRE 2026" title="Planificador inteligente" description="Alternativas compatibles con tus horarios y preferencias." />
        </div>

        <div ref={topSaveRef} className="action-group">
          {!loadingOffer && !offerError && hasPlanSelected && renderSaveButton("button save-plan-btn")}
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

      {loadingOffer ? (
        <section className="academic-picker card" role="status" aria-live="polite" style={{ padding: "24px" }}>
          <p className="eyebrow" style={{ margin: "0 0 6px" }}>PLANIFICADOR</p>
          <p style={{ margin: 0, fontSize: "14px", color: "var(--muted)" }}>
            Cargando oferta académica y tus materias habilitadas…
          </p>
        </section>
      ) : !offerError && !hasPlanSelected ? (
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
          {offerError ? (
            <p className="inline-error-message" role="alert">{offerError}</p>
          ) : subjectGroups.length === 0 && (
            <p className="inline-error-message" role="status">
              No hay comisiones para tus materias habilitadas. Revisá tus materias aprobadas y en curso en{" "}
              <Link to="/situacion-academica">Situación académica</Link>.
            </p>
          )}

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
            requiredSubjectsCount={countModes(appliedRestrictions.subjectModes, "required")}
            blockedDayCount={appliedRestrictions.blockedDays.length}
            timeRestrictionCount={appliedRestrictions.timeRestrictions.length}
          />

          <RestrictionsDrawer
            open={restrictionsOpen}
            targetSubjectsCount={draftTargetSubjectsCount}
            setTargetSubjectsCount={setDraftTargetSubjectsCount}
            preferredCommissions={draftPreferredCommissions}
            setPreferredCommissions={setDraftPreferredCommissions}
            subjectModes={draftSubjectModes}
            setSubjectModes={setDraftSubjectModes}
            selectedSubjectConfig={selectedSubjectConfig}
            setSelectedSubjectConfig={setSelectedSubjectConfig}
            subjectGroups={subjectGroups}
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

          {showFloatingSave && renderSaveButton("button save-plan-btn floating-save-plan")}
        </>
      )}
    </>
  )
}