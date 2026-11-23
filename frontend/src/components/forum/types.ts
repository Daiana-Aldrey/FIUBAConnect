// Tipos compartidos de publicaciones del foro (espejo de ForumController en el backend).

export type Vote = 'LIKE' | 'DISLIKE' | null;
export type ForumAuthor = { id: number; name: string; avatar_url?: string | null };
export type ForumTopic = { id: number; name: string };
export type ForumSubject = { code: string; name: string };
export type ForumProfessorship = { id: number; name: string };
export type PostTag = { slug: string; name: string };

export interface ForumComment {
  id: number;
  parent_id: number | null;
  root_id: number | null;
  depth: number;
  author: ForumAuthor;
  body: string;
  created_at: string;
  can_delete: boolean;
  accepted: boolean;
  can_accept: boolean;
  likes_count: number;
  dislikes_count: number;
  vote_by_me: Vote;
  replies_count: number;
  /** Total de descendientes (todos los niveles), para saber si hay más hilo que expandir. */
  descendants_count: number;
  preview_replies: ForumComment[];
}

export interface CommentsPage {
  items: ForumComment[];
  page: number;
  size: number;
  total_elements: number;
  total_pages: number;
}

export interface PostSummary {
  id: number;
  /** null en las publicaciones unificadas: se comportan como consultas. COMMENT = respuesta en el hilo. */
  type: 'QUESTION' | 'MATERIAL' | 'COMMENT' | null;
  title: string;
  excerpt: string;
  author: ForumAuthor;
  created_at: string;
  subject: ForumSubject;
  professorship: ForumProfessorship | null;
  topic: ForumTopic | null;
  material_kind: string | null;
  outdated: boolean;
  comments_count: number;
  likes_count: number;
  dislikes_count: number;
  vote_by_me: Vote;
  tags: PostTag[];
}

export interface PostsPage {
  items: PostSummary[];
  page: number;
  size: number;
  total_elements: number;
  total_pages: number;
}

export interface FeedItem {
  post: PostSummary;
  score: number;
  recommendation_reason?: string | null;
  reason_kind: 'SUBJECT' | 'TAG' | 'SOCIAL' | 'QUALITY' | 'FRESH';
}

export interface FeedResponse {
  items: FeedItem[];
  page: number;
  size: number;
  has_more: boolean;
  total_elements?: number;
  total_pages?: number;
}

export const ratingContentType = (type: PostSummary['type']) =>
  type === 'COMMENT' ? 'COMMENT' : type === 'MATERIAL' ? 'POST_MATERIAL' : 'POST_QUESTION';

export function formatForumDate(iso: string) {
  return new Intl.DateTimeFormat('es-AR', { day: '2-digit', month: 'short', year: 'numeric' }).format(new Date(iso));
}
