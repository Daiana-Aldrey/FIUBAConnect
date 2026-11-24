import type { PlanType } from "./types"

export const ENABLED_SUBJECT_CODES = new Set(["CB001", "CB002", "CB003", "CB051", "CB100", "TB023"])

export const MAX_TARGET_SUBJECTS = 6

export const CALENDAR_START_HOUR = 7

export const CALENDAR_ROW_HEIGHT = 44

export const CALENDAR_DAYS = ["LUN", "MAR", "MIÉ", "JUE", "VIE", "SÁB"]

export const CALENDAR_TIME_SLOTS = Array.from({ length: 17 }, (_, index) => {
  const hour = index + CALENDAR_START_HOUR
  return `${hour.toString().padStart(2, "0")}:00`
})

export const DAYS_LIST = ["Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado"]

export const PLAN_TYPE_OPTIONS: { type: PlanType; label: string; description: string }[] = [
  {
    type: "EQUILIBRADO",
    label: "Equilibrado",
    description: "Busca el equilibrio entre la carga horaria y la cantidad de dias de cursada.",
  },
  {
    type: "COMPACTO",
    label: "Compacto",
    description: "Prioriza reducir los dias de cursada.",
  },
  {
    type: "FLEXIBLE",
    label: "Flexible",
    description: "Prioriza tus preferencias sin penalizar la cantidad de días.",
  },
]

export const CAMPUS_OPTIONS: { value: "PASEO_COLON" | "LAS_HERAS" | null; label: string }[] = [
  { value: null, label: "Cualquiera" },
  { value: "PASEO_COLON", label: "Paseo Colón" },
  { value: "LAS_HERAS", label: "Las Heras" },
]

export const HOURS_OPTIONS = Array.from({ length: 17 }, (_, index) => {
  const hour = index + 7
  return `${hour.toString().padStart(2, "0")}:00`
})
