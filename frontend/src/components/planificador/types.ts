import type { Dispatch, SetStateAction } from "react"
import type { GeneratedSchedulePlan, SchedulerSection, SchedulerSectionSchedule } from "../../api/scheduler"

export interface Chair {
  id: string
  subject: string
  subjectCode: string
  chair: string
  sectionCode: string
  schedule: string
  schedules?: SchedulerSectionSchedule[]
  colorCode?: string
}

export interface SubjectGroup {
  subjectCode: string
  subjectName: string
  commissions: {
    id: string
    sectionCode: string
    professor: string
    scheduleSummary: string
  }[]
}

export interface PlanMetric {
  name: string
  label: string
  hours: string
  days: string
  score: string
  description: string
}

export interface ScheduleBlock {
  row: number
  col: number
  startTime?: string
  endTime?: string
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

export type SubjectMode = "optional" | "required" | "excluded"

export type CampusPreference = SchedulerSection["campus"] | null

export interface RestrictionsDrawerProps {
  open: boolean
  targetSubjectsCount: number
  setTargetSubjectsCount: Dispatch<SetStateAction<number>>
  preferredCommissions: Record<string, string>
  setPreferredCommissions: Dispatch<SetStateAction<Record<string, string>>>
  subjectModes: Record<string, SubjectMode>
  setSubjectModes: Dispatch<SetStateAction<Record<string, SubjectMode>>>
  selectedSubjectConfig: string | null
  setSelectedSubjectConfig: Dispatch<SetStateAction<string | null>>
  subjectGroups: SubjectGroup[]
  preferredCampus: CampusPreference
  setPreferredCampus: Dispatch<SetStateAction<CampusPreference>>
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