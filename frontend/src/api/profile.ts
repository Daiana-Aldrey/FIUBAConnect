export interface Career {
  code: string;
  name: string;
}

export interface PersonalProfile {
  institutionalEmail: string;
  padron: string | number | null;
  firstName: string | null;
  lastName: string | null;
  career: Career | null;
  phone: string | null;
  bio: string | null;
}

export async function fetchPersonalProfile(): Promise<PersonalProfile> {
  const response = await fetch('/api/users/me', {
    credentials: 'include',
  });

  if (!response.ok) {
    throw new Error('No se pudieron cargar los datos personales.');
  }

  return response.json();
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
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  const csrfToken = match ? decodeURIComponent(match[1]) : null;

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

  return response.json();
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
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  const csrfToken = match ? decodeURIComponent(match[1]) : null;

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
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  const csrfToken = match ? decodeURIComponent(match[1]) : null;

  const response = await fetch('/api/users/me/avatar', {
    method: 'PUT',
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
      ...(csrfToken ? { 'X-XSRF-TOKEN': csrfToken } : {}),
    },
    body: JSON.stringify({ avatarUrl }),
  });

  if (!response.ok) {
    throw new Error('No se pudo guardar el avatar.');
  }

  return response.json();
}