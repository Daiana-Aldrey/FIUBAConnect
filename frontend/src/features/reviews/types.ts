export interface ReviewSubject { id: number; code: string; name: string; career: string; plan: string }
export interface ReviewSchedule {
  day: string;
  start: string;
  end: string;
  type: string;
}

export interface ReviewSection {
  id: number;
  code: string;
  period: Period;
  professors: string[];
  reviewCount: number;
  rating: number | null;
  schedules: ReviewSchedule[];
}
export interface Period { year: number; semester: number }
export interface Review {
  id: number; authorId: number; author: string; period: Period; rating: number; comment?: string; old: boolean; createdAt: string; mine: boolean;
  explanations?: number; workload?: number; material?: number; organization?: number;
}
export interface ReviewsResult {
  section: { code: string; period: Period; campus: string; professors: string[]; schedules: { day: string; start: string; end: string; type: string }[] };
  summary: { count: number; rating?: number; explanations?: number; workload?: number; material?: number; organization?: number };
  reviews: Review[]; oldReviews?: Review[]; page: number; size: number; oldAfterSemesters: number;
}
export function periodLabel(period: Period): string {
  return `${period.semester === 0 ? 'Verano' : `${period.semester}C`} ${period.year}`;
}
