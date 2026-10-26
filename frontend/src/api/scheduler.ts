export interface SchedulerSection {
  id: string
  subjectCode: string
  subjectName: string
  sectionCode: string
  professor: string
  campus: "PASEO_COLON" | "LAS_HERAS"
  modality: "PRESENCIAL" | "VIRTUAL" | "HIBRIDO"
  scheduleSummary: string
  schedules: SchedulerSectionSchedule[]
  colorCode: string
}

export interface SchedulerSectionSchedule {
  day: "LUN" | "MAR" | "MIE" | "JUE" | "VIE" | "SAB"
  dayOfWeek: string
  startTime: string
  endTime: string
  classType: string
}

export interface GeneratedSchedulePlan {
  sections: {
    id: string
    subjectCode: string
    professor: string
    schedules: {
      day: SchedulerSectionSchedule["day"]
      startTime: number
      endTime: number
    }[]
  }[]
  score: number
  planType: "EQUILIBRADO" | "COMPACTO" | "FLEXIBLE"
  totalWeeklyHours: number
  totalDays: number
}

export interface GeneratePlansRequest {
  availableSections: {
    id: string
    subjectCode: string
    professor: string
    campus: SchedulerSection["campus"]
    modality: SchedulerSection["modality"]
    schedules: {
      day: SchedulerSectionSchedule["day"]
      startTime: number
      endTime: number
    }[]
  }[]
  preferences: {
    blockedIntervals: {
      day: SchedulerSectionSchedule["day"]
      startTime: number
      endTime: number
    }[]
    preferredCampus: SchedulerSection["campus"] | null
    preferredModality: SchedulerSection["modality"] | null
    preferredProfessors: Record<string, string>
    selectedPlanType: GeneratedSchedulePlan["planType"]
    targetSubjectCount: number
    weights: null
  }
}

function csrfHeaders(): HeadersInit {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/)
  return match ? { "X-XSRF-TOKEN": decodeURIComponent(match[1]) } : {}
}

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const response = await fetch(url, { credentials: "include", ...init })
  if (!response.ok) {
    throw new Error(`No se pudo completar la operación (HTTP ${response.status}).`)
  }
  return response.json() as Promise<T>
}

export function fetchSchedulerSections(): Promise<SchedulerSection[]> {
  return request("/api/v1/scheduler/sections")
}

export function generateSchedulePlans(requestBody: GeneratePlansRequest): Promise<{
  plans: GeneratedSchedulePlan[]
  totalOptionsFound: number
}> {
  return request("/api/v1/scheduler/generate-plans", {
    method: "POST",
    headers: { "Content-Type": "application/json", ...csrfHeaders() },
    body: JSON.stringify(requestBody),
  })
}