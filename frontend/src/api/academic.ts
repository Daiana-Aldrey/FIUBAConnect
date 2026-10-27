export interface AcademicPrerequisite {
  code: string;
  name: string;
  approved: boolean;
}

export interface AcademicSubject {
  code: string;
  name: string;
  approved: boolean;
  eligible: boolean;
  prerequisites: AcademicPrerequisite[];
  credits: number;
  category: string;
  blockingReasons: string[];
  minCredits: number;
  cbc: boolean;
  requiresCbc: boolean;
}

export interface AcademicCategoryCreditProgress {
  category: string;
  requiredCredits: number;
  approvedCredits: number;
  countedCredits: number;
}

export interface AcademicCreditProgress {
  requiredCredits: number;
  countedCredits: number;
  remainingCredits: number;
  percentage: number;
  categories: AcademicCategoryCreditProgress[];
}

export interface AcademicStatus {
  careerCode: string | null;
  planCode: string | null;
  catalogAvailable: boolean;
  historyLoaded: boolean;
  approvedCount: number;
  availableCount: number;
  subjects: AcademicSubject[];
  approvedCredits: number;
  creditProgress: AcademicCreditProgress | null;
}

export interface ApprovedSubject {
  subjectCode: string;
  grade: number | null;
  approvedOn: string | null;
}

export interface AcademicCourse {
  subjectCode: string;
  state: 'IN_PROGRESS' | 'COMPLETED';
  grade: number | null;
  completedOn: string | null;
}

export interface AcademicProgress {
  planCode: string | null;
  historyLoaded: boolean;
  approvedSubjects: ApprovedSubject[];
  courses: AcademicCourse[];
  retakenSubjects: string[];
}

export interface AcademicProgressUpdate {
  planCode: string;
  approvedSubjects: ApprovedSubject[];
  courses: AcademicCourse[];
  retakenSubjects: string[];
}

async function checkResponse(response: Response): Promise<void> {
  if (response.ok) return;

  const error = await response.json().catch(() => null);

  throw new Error(
    error?.detail ||
    error?.message ||
    `No se pudo completar la operación (HTTP ${response.status}).`
  );
}

function getCsrfToken(): string | null {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : null;
}

async function getAcademic<T>(resource: string): Promise<T> {
  const response = await fetch(`/api/academic/${resource}`, {
    credentials: 'include',
  });

  await checkResponse(response);
  return response.json() as Promise<T>;
}

async function putAcademic(resource: string, data: unknown): Promise<void> {
  const csrfToken = getCsrfToken();
  const response = await fetch(`/api/academic/${resource}`, {
    method: 'PUT',
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
      ...(csrfToken ? { 'X-XSRF-TOKEN': csrfToken } : {}),
    },
    body: JSON.stringify(data),
  });

  await checkResponse(response);
}

export function fetchAcademicStatus(): Promise<AcademicStatus> {
  return getAcademic<AcademicStatus>('status');
}

export function fetchAcademicProgress(): Promise<AcademicProgress> {
  return getAcademic<AcademicProgress>('progress');
}

export function saveAcademicProgress(data: AcademicProgressUpdate): Promise<void> {
  return putAcademic('progress', data);
}

export interface AcademicPlanOption {
  code: string;
  name: string;
  catalogAvailable: boolean;
}

export function fetchAcademicPlans(): Promise<AcademicPlanOption[]> {
  return getAcademic<AcademicPlanOption[]>('plans');
}

/** Selecciona un plan sin modificar las materias aprobadas. */
export function selectAcademicPlan(planCode: string): Promise<void> {
  return putAcademic('plan', { planCode });
}
