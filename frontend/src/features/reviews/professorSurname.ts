export function professorSurname(professors: string[]): string {
  const roles = [
    /\(\s*profesor(?:\/a|a)?\s+adjunto(?:\/a|a)?\s*\)/i,
    /\(\s*profesor(?:\/a|a)?\s+asociado(?:\/a|a)?\s*\)/i,
    /\(\s*profesor(?:\/a|a)?\s+titular(?:\/a)?\s*\)/i,
  ];
  for (const role of roles) {
    const professor = professors.find(name => role.test(name));
    if (professor) return professor.trim().split(/\s+/)[0];
  }
  return '';
}
