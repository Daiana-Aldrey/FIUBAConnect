import type { Dispatch, SetStateAction } from "react"
import type { GeneratedSchedulePlan, SchedulerSectionSchedule } from "../../api/scheduler"

export interface Chair {
  subject: string
  subjectCode: string
  chair: string
  sectionCode: string
  schedule: string
  rating: string
  tone: string
}

export interface SubjectGroup {
  subjectName: string
  commissions: {
    sectionCode: string
    professor: string
    scheduleSummary: string
  }[]
}

export interface PlanSectionDetail {
  subjectName: string
  professor: string
  scheduleSummary: string
  classroom: string
}

export interface PlanMetric {
  id?: string
  name: string
  label: string
  hours: string
  days: string
  difficulty: string
  description: string
  sectionsDetail?: PlanSectionDetail[]
}

export interface ScheduleBlock {
  row: number
  col: number
  name: string
  detail: string
  time: string
  color: string
}

export interface TimeRestriction {
  id: string
  day: string
  from: string
  to: string
}

export interface RestrictionsDrawerProps {
  open: boolean
  targetSubjectsCount: number
  setTargetSubjectsCount: Dispatch<SetStateAction<number>>
  preferredCommissions: Record<string, string>
  setPreferredCommissions: Dispatch<SetStateAction<Record<string, string>>>
  selectedSubjectConfig: string | null
  setSelectedSubjectConfig: Dispatch<SetStateAction<string | null>>
  subjectGroups: SubjectGroup[]
  modality: string
  setModality: Dispatch<SetStateAction<string>>
  blockedDays: string[]
  setBlockedDays: Dispatch<SetStateAction<string[]>>
  timeRestrictions: TimeRestriction[]
  setTimeRestrictions: Dispatch<SetStateAction<TimeRestriction[]>>
  selectedDayConfig: string | null
  setSelectedDayConfig: Dispatch<SetStateAction<string | null>>
  newFrom: string
  setNewFrom: Dispatch<SetStateAction<string>>
  newTo: string
  setNewTo: Dispatch<SetStateAction<string>>
  restrictionError: string | null
  setRestrictionError: Dispatch<SetStateAction<string | null>>
  onAddTimeRestriction: (day: string) => void
  onRemoveTimeRestriction: (id: string) => void
  onApply: () => void
  onClose: () => void
}

export type PlanType = GeneratedSchedulePlan["planType"]
export type ScheduleDay = SchedulerSectionSchedule["day"]