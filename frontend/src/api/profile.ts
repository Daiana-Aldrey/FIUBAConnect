import { readCsrfToken } from './csrf';
export interface Career {
  code: string;
  name: string;
}

export const ENABLED_CAREER_CODE = '036';

export function isCareerEnabled(career: Pick<Career, 'code'>): boolean {
  return career.code === ENABLED_CAREER_CODE;
}

export interface PersonalProfile {
  institutionalEmail: string;
  padron: string | number | null;
  firstName: string | null;
  lastName: string | null;
  career: Career | null;
  phone: string | null;
  bio: string | null;
  avatarUrl?: string | null;
}

let cachedProfile: PersonalProfile | null = null;
let inFlightProfileRequest: Promise<PersonalProfile> | null = null;

export function getCachedPersonalProfile(): PersonalProfile | null {
  return cachedProfile;
}

export function invalidatePersonalProfileCache(): void {
  cachedProfile = null;
  inFlightProfileRequest = null;
}

export async function fetchPersonalProfile(options?: { force?: boolean }): Promise<PersonalProfile> {
  if (!options?.force && cachedProfile) {
    return cachedProfile;
  }
  if (!options?.force && inFlightProfileRequest) {
    return inFlightProfileRequest;
  }

  const request = fetch('/api/users/me', {
    credentials: 'include',
  })
    .then(async (response) => {
      if (!response.ok) {
        throw new Error('No se pudieron cargar los datos personales.');
      }
      const profile: PersonalProfile = await response.json();
      cachedProfile = profile;
      return profile;
    })
    .finally(() => {
      if (inFlightProfileRequest === request) {
        inFlightProfileRequest = null;
      }
    });

  inFlightProfileRequest = request;
  return request;
}

export async function fetchCareers(): Promise<Career[]> {
  const response = await fetch('/api/careers', {
    credentials: 'include',
  });

  if (!response.ok) {
    throw new Error('No se pudieron cargar las carreras.');
  }

  return response.json();
}

export interface UpdatePersonalProfile {
  firstName: string;
  lastName: string;
  careerCode: string;
  phone: string;
  bio: string;
  padron: string;
}

export async function savePersonalProfile(
  data: UpdatePersonalProfile
): Promise<{ message: string; profile: PersonalProfile }> {
  const csrfToken = readCsrfToken();

  const response = await fetch('/api/users/me', {
    method: 'PUT',
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
      ...(csrfToken ? { 'X-XSRF-TOKEN': csrfToken } : {}),
    },
    body: JSON.stringify(data),
  });

  if (!response.ok) {
    if (response.status === 403) {
      throw new Error('No se pudo autorizar el guardado. Recargá la página.');
    }

    const result = await response.json().catch(() => null);
    const messages = result?.errors
      ?.map((error: { message: string }) => error.message)
      .join(' ');

    throw new Error(messages || 'No se pudieron guardar los datos personales.');
  }

  const result: { message: string; profile: PersonalProfile } = await response.json();
  cachedProfile = result.profile;
  return result;
}

export interface SocialNetwork {
  name: string;
  link: string;
}

export async function fetchSocialNetworks(): Promise<SocialNetwork[]> {
  const response = await fetch('/api/users/me/s_nets', {
    credentials: 'include',
  });

  if (!response.ok) {
    throw new Error('No se pudieron cargar las redes sociales.');
  }

  return response.json();
}

export async function saveSocialNetworks(
  networks: SocialNetwork[]
): Promise<SocialNetwork[]> {
  const csrfToken = readCsrfToken();

  const response = await fetch('/api/users/me/s_nets', {
    method: 'PUT',
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
      ...(csrfToken ? { 'X-XSRF-TOKEN': csrfToken } : {}),
    },
    body: JSON.stringify(networks),
  });

  if (!response.ok) {
    const result = await response.json().catch(() => null);
    throw new Error(
      result?.errors?.[0]?.message ||
      `No se pudieron guardar las redes sociales (HTTP ${response.status}).`
    );
  }

  return response.json();
}

export async function saveAvatar(avatarUrl: string): Promise<{ message: string; avatarUrl: string }> {
  const csrfToken = readCsrfToken();
  const normalizedAvatarUrl = avatarUrl.startsWith('/api/storage/avatars/')
    ? avatarUrl.slice('/api/storage/'.length).split('?')[0]
    : avatarUrl;

  const response = await fetch('/api/users/me/avatar', {
    method: 'PATCH',
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
      ...(csrfToken ? { 'X-XSRF-TOKEN': csrfToken } : {}),
    },
    body: JSON.stringify({ avatarUrl: normalizedAvatarUrl }),
  });

  if (!response.ok) {
    throw new Error('No se pudo guardar el avatar.');
  }

  const result: { message: string; avatarUrl: string } = await response.json();
  if (cachedProfile) {
    cachedProfile = { ...cachedProfile, avatarUrl: result.avatarUrl };
  }
  return result;
}

/** Sube una foto propia como avatar. El backend la guarda y devuelve su ruta. */
export async function uploadAvatar(file: File): Promise<{ message: string; avatarUrl: string }> {
  const csrfToken = readCsrfToken();

  const formData = new FormData();
  formData.append('file', file);

  const response = await fetch('/api/users/me/avatar/upload', {
    method: 'POST',
    credentials: 'include',
    headers: csrfToken ? { 'X-XSRF-TOKEN': csrfToken } : {},
    body: formData,
  });

  if (!response.ok) {
    throw new Error('No se pudo subir la imagen del avatar.');
  }

  const result: { message: string; avatarUrl: string } = await response.json();
  if (cachedProfile) {
    cachedProfile = { ...cachedProfile, avatarUrl: result.avatarUrl };
  }
  return result;
}

/**
 * Las fotos propias se guardan como claves de MinIO ("avatars/user_123.jpg") y se sirven
 * autenticadas desde /api/storage. Los avatares de DiceBear ya son URLs absolutas.
 */
export function resolveAvatarUrl(avatarUrl: string | null | undefined): string | null {
  const trimmed = avatarUrl?.trim();
  if (!trimmed || trimmed.includes('seed=placeholder')) return null;
  if (trimmed.startsWith('avatars/')) return `/api/storage/${trimmed}`;
  if (trimmed.startsWith('/avatars/')) return `/api/storage${trimmed}`;
  return trimmed;
}
