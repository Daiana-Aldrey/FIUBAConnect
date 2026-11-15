export interface QueryMatchableSubject {
  id: string | number;
  code?: string;
  name: string;
}

/** Normalizes text for accent- and case-insensitive subject matching. */
export function normalizeSubjectText(value: string): string {
  return value
    .normalize('NFD')
    .replace(/\p{M}+/gu, '')
    .toLowerCase()
    .trim()
    .replace(/\s+/g, ' ');
}

/** Resolves a subject from `subjectId`, `subjectCode`, or `subject` query params. */
export function findMatchingSubject<T extends QueryMatchableSubject>(
  subjects: T[],
  searchParams: URLSearchParams,
): T | undefined {
  const qId = searchParams.get('subjectId')?.trim();
  const qCode = searchParams.get('subjectCode')?.trim();
  const qName = searchParams.get('subject')?.trim();
  if (!qId && !qCode && !qName) return undefined;

  if (qId) {
    const byId = subjects.find((s) => String(s.id) === qId);
    if (byId) return byId;
  }
  if (qCode) {
    const normCode = normalizeSubjectText(qCode);
    const byCode = subjects.find(
      (s) =>
        (s.code && normalizeSubjectText(s.code) === normCode) ||
        normalizeSubjectText(String(s.id)) === normCode,
    );
    if (byCode) return byCode;
  }
  if (qName) {
    const normName = normalizeSubjectText(qName);
    return (
      subjects.find((s) => normalizeSubjectText(s.name) === normName) ??
      subjects.find((s) => normalizeSubjectText(s.name).includes(normName))
    );
  }
  return undefined;
}
