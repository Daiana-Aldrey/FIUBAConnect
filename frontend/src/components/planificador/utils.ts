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

export const translateScheduleDays = (summary: string): string => {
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

export const timeFromApiNumber = (time: number): string => {
  const value = time.toString().padStart(4, "0")
  return `${value.slice(0, 2)}:${value.slice(2)}`
}

export const timeToRow = (startTime: string): number => {
  const hour = Number.parseInt(startTime.split(":")[0], 10)
  if (hour <= 14) return 0
  if (hour <= 16) return 1
  if (hour <= 18) return 2
  if (hour <= 20) return 3
  return 4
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