// src/components/forum/forumCategory.ts

/** Categoría de la materia en el plan, tal como la informa /api/forums/subject-forums. */
export type ForumCategory = 'CBC' | 'OBLIGATORIA' | 'ELECTIVA' | 'OTRA';

/** Clase CSS que define la paleta de cada categoría (ver foros.css). */
export const CATEGORY_CLASS: Record<ForumCategory, string> = {
  CBC: 'foros-cat--cbc',
  OBLIGATORIA: 'foros-cat--obligatoria',
  ELECTIVA: 'foros-cat--electiva',
  OTRA: 'foros-cat--otra',
};
