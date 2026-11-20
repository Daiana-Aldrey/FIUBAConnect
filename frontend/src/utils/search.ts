/** Longitud mínima (tras recortar espacios) requerida para empezar a mostrar coincidencias en buscadores. */
export const MIN_SEARCH_LENGTH = 3;

export const MIN_SEARCH_HINT = `Escribí al menos ${MIN_SEARCH_LENGTH} caracteres para buscar.`;

/** Indica si el usuario escribió texto pero aún no alcanza el mínimo para buscar. */
export function isQueryTooShort(query: string): boolean {
  const len = query.trim().length;
  return len > 0 && len < MIN_SEARCH_LENGTH;
}

/** Indica si el texto ingresado alcanza el mínimo requerido para buscar. */
export function hasSearchableQuery(query: string): boolean {
  return query.trim().length >= MIN_SEARCH_LENGTH;
}
