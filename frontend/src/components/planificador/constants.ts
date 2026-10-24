import type { PlanType } from "./types"

export const drawerStyles = `
  @keyframes drawerFadeIn {
    from { opacity: 0; }
    to { opacity: 1; }
  }
  @keyframes drawerSlideIn {
    from { transform: translateX(100%); }
    to { transform: translateX(0); }
  }
`

export const ENABLED_SUBJECT_CODES = new Set(["CB001", "CB002", "CB003", "CB051", "CB100", "TB023"])

export const CALENDAR_DAYS = ["LUN 16", "MAR 17", "MIÉ 18", "JUE 19", "VIE 20"]

export const DAYS_LIST = ["Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado"]

export const PLAN_TYPE_OPTIONS: { type: PlanType; label: string; description: string }[] = [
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
]

export const HOURS_OPTIONS = Array.from({ length: 17 }, (_, index) => {
  const hour = index + 7
  return `${hour.toString().padStart(2, "0")}:00`
})