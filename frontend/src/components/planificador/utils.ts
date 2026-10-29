import { CALENDAR_START_HOUR, CALENDAR_TIME_SLOTS } from "./constants"
import type { ScheduleDay } from "./types"

export const dayToCol = (day: string): number => {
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

export const dayCodeFor = (day: string): ScheduleDay => {
  const map: Record<string, ScheduleDay> = {
    Lunes: "LUN",
    Martes: "MAR",
    Miércoles: "MIE",
    Jueves: "JUE",
    Viernes: "VIE",
    Sábado: "SAB",
  }
  return map[day] ?? "LUN"
}

export const timeToApiNumber = (time: string): number => Number(time.replace(":", ""))

export const timeFromApiNumber = (time: number | string): string => {
  if (typeof time === "string" && time.includes(":")) {
    return time.replace(/::+/g, ":")
  }
  const value = time.toString().padStart(4, "0")
  return `${value.slice(0, 2)}:${value.slice(2, 4)}`
}

export function formatTimeStr(t: string | number | undefined): string {
  if (!t) return ""
  const str = String(t).trim().replace(/::+/g, ":")
  if (str.includes(":")) {
    const parts = str.split(":")
    return `${parts[0].padStart(2, "0")}:${parts[1].padStart(2, "0")}`
  }
  const num = str.padStart(4, "0")
  return `${num.slice(0, 2)}:${num.slice(2, 4)}`
}

export const timeToRow = (startTime: string): number => {
  const hour = Number.parseInt(startTime.split(":")[0], 10)
  if (Number.isNaN(hour)) return 0
  return Math.max(0, Math.min(CALENDAR_TIME_SLOTS.length - 1, hour - CALENDAR_START_HOUR))
}

export const timeToMinutes = (time: string): number => {
  const [hours, minutes] = time.split(":").map(Number)
  return hours * 60 + minutes
}

export const minutesToTime = (minutes: number): string => {
  const hours = Math.floor(minutes / 60)
  const remainingMinutes = minutes % 60
  return `${hours.toString().padStart(2, "0")}:${remainingMinutes.toString().padStart(2, "0")}`
}

export const SEMESTER_PERIODS_2026 = [
  { start: "2026-03-09", end: "2026-06-26" },
  { start: "2026-08-18", end: "2026-12-03" },
] as const

export const semesterScheduleDates = (
  dayColumn: number,
  periods: readonly { start: string; end: string }[] = SEMESTER_PERIODS_2026,
): string[] => {
  const dates: string[] = []

  for (const period of periods) {
    const [startYear, startMonth, startDay] = period.start.split("-").map(Number)
    const [endYear, endMonth, endDay] = period.end.split("-").map(Number)
    const startDate = new Date(startYear, startMonth - 1, startDay)
    const endDate = new Date(endYear, endMonth - 1, endDay)

    const startDayColumn = (startDate.getDay() + 6) % 7
    const daysUntilFirst = (dayColumn - startDayColumn + 7) % 7
    const current = new Date(startYear, startMonth - 1, startDay + daysUntilFirst)

    while (current <= endDate) {
      const year = current.getFullYear()
      const month = (current.getMonth() + 1).toString().padStart(2, "0")
      const day = current.getDate().toString().padStart(2, "0")
      dates.push(`${year}-${month}-${day}`)
      current.setDate(current.getDate() + 7)
    }
  }

  return dates
}

export const nextScheduleDate = (dayColumn: number, startTime: string, now = new Date()): string => {
  const currentDayColumn = (now.getDay() + 6) % 7
  let daysUntil = (dayColumn - currentDayColumn + 7) % 7
  const currentMinutes = now.getHours() * 60 + now.getMinutes()
  if (daysUntil === 0 && timeToMinutes(startTime) <= currentMinutes) {
    daysUntil = 7
  }

  const date = new Date(now.getFullYear(), now.getMonth(), now.getDate() + daysUntil)
  const year = date.getFullYear()
  const month = (date.getMonth() + 1).toString().padStart(2, "0")
  const day = date.getDate().toString().padStart(2, "0")
  return `${year}-${month}-${day}`
}

export function cleanProfessorName(raw: string): string {
  if (!raw) return "Docente a confirmar"

  const parts = raw.split(",").map((p) => p.trim())
  const adjuntos = parts.filter((p) => /adjunto/i.test(p))

  if (adjuntos.length > 0) {
    return adjuntos
      .map((a) => a.replace(/\s*\((profesor\/a\s+)?adjunto\/a\)/gi, "").trim())
      .join(", ")
  }

  return parts[0].replace(/\s*\([^)]*\)/g, "").trim() || raw
}

export function formatBlockDetail(rawDetail: string): string {
  if (!rawDetail) return ""

  const parts = rawDetail.split("·").map((part) => part.trim())
  const profPart = parts[0] || ""
  const campusPart = parts[1] || ""

  const cleanProf = profPart.replace(/\s*\([^)]*\)/g, "").trim()

  let cleanCampus = campusPart
    .replace(/PASEO_COLON/gi, "Paseo Colón")
    .replace(/LAS_HERAS/gi, "Las Heras")
    .replace(/CIUDAD_UNIVERSITARIA/gi, "Ciudad Universitaria")
    .replace(/_/g, " ")

  return cleanCampus ? `${cleanProf} · ${cleanCampus}` : cleanProf
}

/**
 * Mapeo de color con prioridad absoluta por materia para match total con el calendario.
 */
export function getSubjectColor(subjectName: string, subjectCode?: string, sectionColor?: string): string {
  const upper = (subjectName || "").toUpperCase()

  // Reglas por nombre de materia
  if (upper.includes("PROBA") || upper.includes("ESTADÍSTICA") || upper.includes("ESTADISTICA")) return "purple"
  if (upper.includes("ANÁLISIS") || upper.includes("ANALISIS")) return "green"
  if (upper.includes("ALGORITMO")) return "blue"
  if (upper.includes("MODELACIÓN") || upper.includes("MODELACION") || upper.includes("NUMÉRICA") || upper.includes("NUMERICA")) return "orange"
  if (upper.includes("ÁLGEBRA") || upper.includes("ALGEBRA")) return "orange"
  if (upper.includes("FÍSICA") || upper.includes("FISICA")) return "rose"
  if (upper.includes("QUÍMICA") || upper.includes("QUIMICA")) return "teal"

  if (sectionColor) {
    const norm = sectionColor.toLowerCase()
    if (norm !== "green" && norm !== "default" && norm !== "primary") {
      return norm
    }
  }

  const str = subjectCode || subjectName || ""
  let hash = 0
  for (let i = 0; i < str.length; i++) {
    hash = str.charCodeAt(i) + ((hash << 5) - hash)
  }
  const palette = ["purple", "green", "blue", "orange", "teal", "rose"]
  return palette[Math.abs(hash) % palette.length]
}