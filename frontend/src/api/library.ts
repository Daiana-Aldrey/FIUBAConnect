import { http, HttpError } from './http';

export type LibraryItemKind = 'NOTE' | 'LINK' | 'IMAGE' | 'DOCUMENT';
export type LibraryItemOrigin = 'OWN' | 'COMMUNITY';
/** Mismos valores que MaterialKind del foro. */
export type MaterialKind = 'APUNTE' | 'EJERCICIO_RESUELTO' | 'RESUMEN' | 'OTRO';

export const KIND_LABELS: Record<LibraryItemKind, string> = {
  NOTE: 'Nota',
  LINK: 'Enlace',
  IMAGE: 'Imagen',
  DOCUMENT: 'Documento',
};

export const ORIGIN_LABELS: Record<LibraryItemOrigin, string> = {
  OWN: 'Mío',
  COMMUNITY: 'De la comunidad',
};

export const MATERIAL_KIND_LABELS: Record<MaterialKind, string> = {
  APUNTE: 'Apunte',
  EJERCICIO_RESUELTO: 'Ejercicio resuelto',
  RESUMEN: 'Resumen',
  OTRO: 'Otro',
};

export function formatMaterialKind(kind: string | null | undefined): string | null {
  if (!kind) return null;
  return MATERIAL_KIND_LABELS[kind as MaterialKind] ?? kind;
}

export interface LibraryItem {
  id: number;
  kind: LibraryItemKind;
  origin: LibraryItemOrigin;
  title: string;
  body: string | null;
  url: string | null;
  file_name: string | null;
  mime_type: string | null;
  size_bytes: number | null;
  subject: { code: string; name: string } | null;
  material_kind: MaterialKind | null;
  source_post: { id: number; title: string; subject_name: string | null } | null;
  source_title: string | null;
  created_at: string;
  updated_at: string;
}

export interface LibraryPage {
  items: LibraryItem[];
  page: number;
  size: number;
  total_elements: number;
  total_pages: number;
  counts: Record<LibraryItemKind, number>;
  origin_counts: Record<LibraryItemOrigin, number>;
}

export interface LibraryFilters {
  q?: string;
  origin?: LibraryItemOrigin | '';
  kind?: LibraryItemKind | '';
  subject_code?: string;
  material_kind?: MaterialKind | '';
  sort?: 'recent' | 'old' | 'az';
  page?: number;
}

export interface LibraryItemInput {
  title: string;
  body?: string;
  url?: string;
  subject_code?: string;
  material_kind?: MaterialKind | '';
}

export type FieldErrors = Partial<Record<'title' | 'body' | 'url' | 'file' | 'subject_code' | 'material_kind' | 'kind', string>>;

export class LibraryApiError extends Error {
  constructor(message: string, public fields: FieldErrors = {}) {
    super(message);
  }
}

/** Traduce los errores del cliente HTTP compartido al formato de campos que usa la biblioteca. */
async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const { method = 'GET', body, headers } = init;
  try {
    return await http.request<T>(method, `/api/library${path}`, body ?? undefined, {
      headers: headers as Record<string, string> | undefined,
    });
  } catch (error) {
    if (!(error instanceof HttpError)) throw new LibraryApiError('No se pudo completar la acción. Intentá nuevamente.');
    if (error.status === 400) {
      const fields: FieldErrors = {};
      for (const fieldError of error.fieldErrors) fields[fieldError.field as keyof FieldErrors] = fieldError.message;
      throw new LibraryApiError('Revisá los datos marcados.', fields);
    }
    if (error.status === 413) throw new LibraryApiError('El archivo supera los 15 MB.', { file: 'El archivo supera los 15 MB.' });
    if (error.status === 415) throw new LibraryApiError(error.message, { file: error.message });
    if (error.status === 404) throw new LibraryApiError('El elemento ya no existe.');
    throw new LibraryApiError('No se pudo completar la acción. Intentá nuevamente.');
  }
}

const json = (body: unknown): RequestInit => ({
  body: JSON.stringify(body),
  headers: { 'Content-Type': 'application/json' },
});

export function listLibraryItems(filters: LibraryFilters, size?: number) {
  const params = new URLSearchParams();
  if (size) params.set('size', String(size));
  Object.entries(filters).forEach(([key, value]) => {
    if (value !== undefined && value !== '') params.set(key, String(value));
  });
  return request<LibraryPage>(`/items?${params}`);
}

export function getLibraryItem(id: number) {
  return request<LibraryItem>(`/items/${id}`);
}

export function createLibraryItem(kind: 'NOTE' | 'LINK', input: LibraryItemInput) {
  return request<LibraryItem>('/items', { method: 'POST', ...json({ kind, ...input }) });
}

export function uploadLibraryFile(file: File, input: LibraryItemInput) {
  const form = new FormData();
  form.append('file', file);
  Object.entries(input).forEach(([key, value]) => { if (value) form.append(key, value); });
  return request<LibraryItem>('/items/upload', { method: 'POST', body: form });
}

export function updateLibraryItem(id: number, input: LibraryItemInput) {
  return request<LibraryItem>(`/items/${id}`, { method: 'PUT', ...json(input) });
}

export function deleteLibraryItem(id: number) {
  return request<void>(`/items/${id}`, { method: 'DELETE' });
}

export function getSavedPostStatus(postId: number) {
  return request<{ saved: boolean; item_id: number | null }>(`/posts/${postId}`);
}

export function savePostToLibrary(postId: number) {
  return request<LibraryItem>(`/posts/${postId}`, { method: 'POST' });
}

export function removePostFromLibrary(postId: number) {
  return request<void>(`/posts/${postId}`, { method: 'DELETE' });
}

export const libraryFileUrl = (id: number, download = false) =>
  `/api/library/items/${id}/file${download ? '?download=true' : ''}`;
