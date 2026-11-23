export function professorSurname(professors: string[]): string {
  const roles = [
    /\(\s*profesor(?:\/a|a)?\s+adjunto(?:\/a|a)?\s*\)/i,
    /\(\s*profesor(?:\/a|a)?\s+asociado(?:\/a|a)?\s*\)/i,
    /\(\s*profesor(?:\/a|a)?\s+titular(?:\/a)?\s*\)/i,
  ];
  for (const role of roles) {
    const professor = professors.find(name => role.test(name));
    if (professor) return professor.trim().split(/[\s,]+/)[0];
  }
  return '';
}

/** Obtiene el apellido/nombre principal de la cátedra para destacar en títulos. */
export function sectionLeadProfessor(professors: string[]): string {
  const byRole = professorSurname(professors);
  if (byRole) return byRole;
  if (professors.length === 0) return '';
  const cleaned = professors[0].replace(/\s*\([^)]*\)/g, '').trim();
  return cleaned.split(/[\s,]+/)[0] ?? '';
}

/** Formato unificado para mostrar la cátedra/comisión priorizando al docente (ej: "Schmidt - Comisión 01"). */
export function sectionTitle(code: string, professors: string[]): string {
  const lead = sectionLeadProfessor(professors);
  return lead ? `${lead} - Comisión ${code}` : `Comisión ${code}`;
}
