import { csrfHeaders } from './csrf';

export interface ReviewValues {
  rating: number;
  explanations: number | null;
  workload: number | null;
  material: number | null;
  organization: number | null;
  comment: string;
}

function sendReview(url: string, method: 'POST' | 'PUT' | 'DELETE', values?: ReviewValues & { subjectId?: number; sectionId?: number }): Promise<Response> {
  return fetch(url, {
    method,
    credentials: 'include',
    headers: { ...csrfHeaders(), ...(values ? { 'Content-Type': 'application/json' } : {}) },
    body: values ? JSON.stringify(values) : undefined,
  });
}

// Cada pantalla conserva sus mensajes de error y el tratamiento del estado HTTP.
export const publishReview = (values: ReviewValues & { subjectId: number; sectionId: number }) => sendReview('/api/reviews', 'POST', values);
export const updateReview = (id: number, values: ReviewValues) => sendReview(`/api/reviews/${id}`, 'PUT', values);
export const deleteReview = (id: number) => sendReview(`/api/reviews/${id}`, 'DELETE');
