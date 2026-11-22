export interface ActivityAttachment {
  file_name: string;
  mime_type?: string;
}

export interface ActivityItemDto {
  id: number;
  actionType: string;
  targetType: string;
  targetId: number;
  subjectCode: string | null;
  metadata: Record<string, any>;
  createdAt: string;
}

export type ActivityCategory = 'publicaciones' | 'comentarios' | 'intercambios';

export interface ActivitySubEntry {
  id: number;
  time: string;
  createdAt: string;
  text: string;
  fullText?: string;
  linkTo?: string;
}

export interface NormalizedActivityItem {
  id: string;
  rawIds: number[];
  primaryItem: ActivityItemDto;
  category: ActivityCategory;
  actionType: string;
  subjectCode: string | null;
  subjectName: string | null;
  actionVerb: string;
  targetTitle: string;
  quotePreview: string | null;
  fullDetailBody: string;
  attachments: ActivityAttachment[];
  linkTo: string;
  linkLabel: string;
  postId: number | null;
  createdAt: string;
  dateKey: string;
  dateGroupLabel: string;
  timeLabel: string;
  fullDateLabel: string;
  subEntries: ActivitySubEntry[];
}

export function getActivityCategory(actionType: string): ActivityCategory {
  if (actionType === 'COMMENT_CREATED') return 'comentarios';
  if (
    actionType === 'MATCH_FOUND' ||
    actionType === 'EXCHANGE_REQUEST_SENT' ||
    actionType === 'CONNECTION_REQUEST_SENT' ||
    actionType === 'CONNECTION_ACCEPTED' ||
    actionType === 'CONNECTION_REJECTED'
  ) {
    return 'intercambios';
  }
  return 'publicaciones';
}

export function getCategoryLabel(category: ActivityCategory): string {
  switch (category) {
    case 'publicaciones':
      return 'Publicaciones';
    case 'comentarios':
      return 'Comentarios';
    case 'intercambios':
      return 'Matches y solicitudes';
  }
}

function localDateKey(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

function capitalizeFirst(value: string): string {
  return value ? value.charAt(0).toUpperCase() + value.slice(1) : value;
}

export function formatDayGroupLabel(isoDate: string): string {
  const date = new Date(isoDate);
  if (Number.isNaN(date.getTime())) return 'Reciente';

  const now = new Date();
  const todayKey = localDateKey(now);
  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  const yesterdayKey = localDateKey(yesterday);
  const itemKey = localDateKey(date);

  const weekday = capitalizeFirst(
    new Intl.DateTimeFormat('es-AR', { weekday: 'long' }).format(date)
  );
  const dayNum = date.getDate();
  const monthShort = new Intl.DateTimeFormat('es-AR', { month: 'short' })
    .format(date)
    .replace('.', '');

  if (itemKey === todayKey) {
    return `Hoy · ${weekday} ${dayNum} ${monthShort}`;
  }
  if (itemKey === yesterdayKey) {
    return `Ayer · ${weekday} ${dayNum} ${monthShort}`;
  }
  return `${weekday} ${dayNum} ${monthShort}`;
}

export function formatTimeLabel(isoDate: string): string {
  const date = new Date(isoDate);
  if (Number.isNaN(date.getTime())) return '';
  return date.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit', hour12: false });
}

export function formatFullDateLabel(isoDate: string): string {
  const date = new Date(isoDate);
  if (Number.isNaN(date.getTime())) return '';
  const day = date.getDate();
  const month = new Intl.DateTimeFormat('es-AR', { month: 'short' }).format(date).replace('.', '');
  const year = date.getFullYear();
  const time = formatTimeLabel(isoDate);
  return `${day} ${month} ${year} · ${time}`;
}

export function isImageAttachment(att: ActivityAttachment): boolean {
  if (att.mime_type?.startsWith('image/')) return true;
  return /\.(png|jpe?g|webp|gif|bmp|svg)$/i.test(att.file_name);
}

function sanitizePostTitle(rawTitle: unknown, fallback = 'Publicación en el foro'): string {
  const text = rawTitle ? String(rawTitle).replace(/#\d+\b/g, '').trim() : '';
  return text || fallback;
}

function getItemPostId(item: ActivityItemDto): number | null {
  if (item.metadata?.post_id != null && Number.isFinite(Number(item.metadata.post_id))) {
    return Number(item.metadata.post_id);
  }
  if (item.targetType === 'POST' && Number.isFinite(Number(item.targetId))) {
    return Number(item.targetId);
  }
  return null;
}

function resolveLink(item: ActivityItemDto): { linkTo: string; linkLabel: string } {
  const postId = getItemPostId(item);
  switch (item.actionType) {
    case 'COMMENT_CREATED':
      return item.targetType === 'COMMENT' && item.targetId
        ? { linkTo: `/foros/p/${item.targetId}`, linkLabel: 'Ver respuesta' }
        : { linkTo: postId ? `/foros/p/${postId}` : '/foros', linkLabel: 'Ir a la publicación original' };
    case 'CONNECTION_REQUEST_SENT':
    case 'CONNECTION_ACCEPTED':
    case 'CONNECTION_REJECTED':
      return {
        linkTo: item.metadata?.target_user_id ? `/perfil/${item.metadata.target_user_id}` : '/conexiones',
        linkLabel: item.metadata?.target_user_id ? 'Ver perfil' : 'Ir a Conexiones',
      };
    case 'EXCHANGE_REQUEST_SENT':
    case 'MATCH_FOUND':
      return {
        linkTo: '/vida-universitaria/cambio-comision',
        linkLabel: 'Ir a Cambio de comisión',
      };
    case 'REVIEW_PUBLISHED': {
      const subjectId = item.metadata?.subject_id;
      const sectionId = item.metadata?.section_id;
      const params = new URLSearchParams();
      if (subjectId != null) params.set('subjectId', String(subjectId));
      if (sectionId != null) params.set('sectionId', String(sectionId));
      const qs = params.toString();
      return {
        linkTo: qs ? `/vida-universitaria/reviews?${qs}` : '/vida-universitaria/reviews',
        linkLabel: 'Ir a Reseñas',
      };
    }
    case 'AGENDA_EVENT_CREATED':
      return {
        linkTo: '/agenda',
        linkLabel: 'Ir a Agenda',
      };
    default:
      return {
        linkTo: postId ? `/foros/p/${postId}` : '/foros',
        linkLabel: 'Ir a la publicación original',
      };
  }
}

function readAttachmentsFromItem(item: ActivityItemDto): ActivityAttachment[] {
  const rawList = item.metadata?.attachments;
  if (Array.isArray(rawList)) {
    const out: ActivityAttachment[] = [];
    for (const entry of rawList) {
      if (entry && typeof entry.file_name === 'string' && entry.file_name.trim()) {
        out.push({ file_name: entry.file_name.trim(), mime_type: entry.mime_type });
      }
    }
    if (out.length > 0) return out;
  }
  if (item.actionType === 'FILE_UPLOADED' && item.metadata?.target_title) {
    return [{
      file_name: String(item.metadata.target_title),
      mime_type: item.metadata?.mime_type,
    }];
  }
  return [];
}

function buildSingleNormalizedItem(
  item: ActivityItemDto,
  attachmentsOverride?: ActivityAttachment[]
): NormalizedActivityItem {
  const category = getActivityCategory(item.actionType);
  const subjectName = item.metadata?.subject_name ? String(item.metadata.subject_name) : null;
  const subjectCode = item.subjectCode;
  const postId = getItemPostId(item);
  const { linkTo, linkLabel } = resolveLink(item);
  const dateObj = new Date(item.createdAt);
  const dateKey = Number.isNaN(dateObj.getTime()) ? 'reciente' : localDateKey(dateObj);
  const timeLabel = formatTimeLabel(item.createdAt);
  const fullDateLabel = formatFullDateLabel(item.createdAt);

  let actionVerb = 'Actividad en';
  let targetTitle = sanitizePostTitle(item.metadata?.post_title || item.metadata?.target_title || item.metadata?.title, 'Actividad');
  let quotePreview: string | null = item.metadata?.quote_preview
    ? String(item.metadata.quote_preview)
    : (item.metadata?.full_body ? String(item.metadata.full_body) : null);
  let fullDetailBody = item.metadata?.full_body ? String(item.metadata.full_body) : '';

  const targetUserName = item.metadata?.target_user_name ? String(item.metadata.target_user_name) : null;
  const subjectDesc = subjectCode && subjectName
    ? `${subjectCode} · ${subjectName}`
    : (subjectCode || subjectName || 'el foro');

  switch (item.actionType) {
    case 'POST_CREATED': {
      actionVerb = subjectCode ? 'Publicaste en' : 'Publicaste';
      targetTitle = sanitizePostTitle(item.metadata?.post_title || item.metadata?.target_title, 'Publicación');
      if (!fullDetailBody) {
        fullDetailBody = quotePreview || `Publicaste "${targetTitle}" en ${subjectDesc}.`;
      }
      break;
    }
    case 'COMMENT_CREATED': {
      actionVerb = 'Comentaste en';
      const postTitle = item.metadata?.post_title
        ? sanitizePostTitle(item.metadata.post_title)
        : sanitizePostTitle(item.metadata?.target_title, 'Publicación en el foro');
      targetTitle = postTitle;
      const commentText = item.metadata?.full_body
        ? String(item.metadata.full_body)
        : (quotePreview || '');
      fullDetailBody = commentText || `Comentaste en "${postTitle}" (${subjectDesc}).`;
      break;
    }
    case 'FILE_UPLOADED': {
      actionVerb = 'Subiste un archivo en';
      const fileName = String(item.metadata?.target_title || 'archivo');
      const postTitle = item.metadata?.post_title ? sanitizePostTitle(item.metadata.post_title) : '';
      targetTitle = postTitle ? `${fileName} (${postTitle})` : fileName;
      quotePreview = quotePreview || (postTitle ? `Adjunto en "${postTitle}" (${subjectDesc})` : `Adjunto en publicación de ${subjectDesc}`);
      fullDetailBody = postTitle
        ? `Adjuntaste "${fileName}" a la publicación "${postTitle}" en ${subjectDesc}.`
        : `Adjuntaste "${fileName}" a una publicación en ${subjectDesc}.`;
      break;
    }
    case 'POST_RATED': {
      actionVerb = 'Valoraste';
      targetTitle = sanitizePostTitle(item.metadata?.post_title || item.metadata?.target_title, 'Publicación');
      fullDetailBody = `Registraste una valoración en "${targetTitle}" (${subjectDesc}).`;
      break;
    }
    case 'REVIEW_PUBLISHED': {
      actionVerb = 'Publicaste una reseña en';
      targetTitle = sanitizePostTitle(item.metadata?.target_title, subjectDesc);
      if (!fullDetailBody) {
        fullDetailBody = `Publicaste una reseña de cursada en ${subjectDesc}.`;
      }
      break;
    }
    case 'EXCHANGE_REQUEST_SENT': {
      actionVerb = 'Publicaste una solicitud de comisión en';
      const fromCourse = item.metadata?.from_course ? String(item.metadata.from_course) : null;
      const toCourse = item.metadata?.to_course ? String(item.metadata.to_course) : null;
      const swapRoute = fromCourse && toCourse ? `Comisión ${fromCourse} → ${toCourse}` : null;
      targetTitle = swapRoute || subjectName || subjectCode || 'Cambio de comisión';
      const statusMap: Record<string, string> = {
        PENDING: 'Búsqueda activa',
        MATCHED: 'Match encontrado',
        ACCEPTED: 'Intercambio confirmado',
        REJECTED: 'Rechazado',
        CANCELLED: 'Cancelado',
      };
      const statusText = item.metadata?.exchange_status ? statusMap[String(item.metadata.exchange_status)] : null;
      quotePreview = statusText || (subjectName ? `${subjectName}` : 'Solicitud de intercambio 1x1');
      fullDetailBody = swapRoute
        ? `Publicaste una solicitud en ${subjectDesc} para cambiar de la comisión ${fromCourse} a la ${toCourse}.${statusText ? `\n\nEstado actual: ${statusText}.` : ''}`
        : `Publicaste una solicitud de cambio de comisión en ${subjectDesc}.`;
      break;
    }
    case 'MATCH_FOUND': {
      actionVerb = 'Concretaste un match en';
      targetTitle = sanitizePostTitle(item.metadata?.target_title, subjectName || subjectCode || 'Cambio de comisión');
      fullDetailBody = `Se encontró un intercambio compatible en ${subjectDesc}.`;
      break;
    }
    case 'CONNECTION_REQUEST_SENT': {
      actionVerb = 'Enviaste solicitud de conexión a';
      targetTitle = targetUserName || 'un estudiante';
      quotePreview = 'Solicitud de conexión académica';
      fullDetailBody = `Enviaste una solicitud de conexión a ${targetTitle} en FIUBA Connect.`;
      break;
    }
    case 'CONNECTION_ACCEPTED': {
      actionVerb = 'Conexión aceptada con';
      targetTitle = targetUserName || 'un estudiante';
      quotePreview = 'Ya forman parte de tu red de conexiones';
      fullDetailBody = `Se aceptó la solicitud de conexión con ${targetTitle}.`;
      break;
    }
    case 'CONNECTION_REJECTED': {
      actionVerb = 'Solicitud rechazada con';
      targetTitle = targetUserName || 'un estudiante';
      quotePreview = 'Solicitud de conexión';
      fullDetailBody = `La solicitud de conexión con ${targetTitle} fue rechazada.`;
      break;
    }
    case 'AGENDA_EVENT_CREATED': {
      actionVerb = 'Agregaste a tu agenda';
      targetTitle = sanitizePostTitle(item.metadata?.target_title, 'Evento académico');
      fullDetailBody = `Creaste un evento en tu Agenda académica: "${targetTitle}".`;
      break;
    }
  }

  return {
    id: `act-${item.id}`,
    rawIds: [item.id],
    primaryItem: item,
    category,
    actionType: item.actionType,
    subjectCode,
    subjectName,
    actionVerb,
    targetTitle,
    quotePreview,
    fullDetailBody,
    attachments: attachmentsOverride ?? readAttachmentsFromItem(item),
    linkTo,
    linkLabel,
    postId,
    createdAt: item.createdAt,
    dateKey,
    dateGroupLabel: formatDayGroupLabel(item.createdAt),
    timeLabel,
    fullDateLabel,
    subEntries: [],
  };
}

function dedupeRawItems(items: ActivityItemDto[]): ActivityItemDto[] {
  const seenIds = new Set<number>();
  const out: ActivityItemDto[] = [];
  for (const item of items) {
    if (seenIds.has(item.id)) continue;
    seenIds.add(item.id);
    out.push(item);
  }
  return out;
}

/**
 * Normaliza la lista cruda de actividad:
 * - Si `smartGrouping` es true:
 *   1) Absorbe eventos `FILE_UPLOADED` dentro de su `POST_CREATED` (mismo postId) para evitar filas duplicadas.
 *   2) Agrupa comentarios en el mismo hilo el mismo día en un solo ítem desplegable.
 *   3) Agrupa solicitudes de cambio de comisión de la misma materia en el mismo día cuando hay más de una.
 * - Si `smartGrouping` es false: muestra cada evento cronológicamente por separado.
 */
export function normalizeActivityItems(
  rawItems: ActivityItemDto[],
  smartGrouping: boolean
): NormalizedActivityItem[] {
  const uniqueItems = dedupeRawItems(rawItems);
  if (uniqueItems.length === 0) return [];

  if (!smartGrouping) {
    // En modo plano, evitamos duplicar el chip de post_files si ya existe una fila FILE_UPLOADED separada
    const uploadedPostIds = new Set<number>();
    for (const item of uniqueItems) {
      if (item.actionType === 'FILE_UPLOADED') {
        const pid = getItemPostId(item);
        if (pid != null) uploadedPostIds.add(pid);
      }
    }
    return uniqueItems.map(item => {
      if (item.actionType === 'POST_CREATED') {
        const pid = getItemPostId(item);
        if (pid != null && uploadedPostIds.has(pid)) {
          return buildSingleNormalizedItem(item, []);
        }
      }
      return buildSingleNormalizedItem(item);
    });
  }

  // Modo agrupación inteligente:
  // 1. Identificamos los POST_CREATED presentes y recolectamos archivos adjuntos asociados al mismo postId
  const postCreatedIds = new Set<number>();
  const extraFilesByPostId = new Map<number, ActivityAttachment[]>();

  for (const item of uniqueItems) {
    if (item.actionType === 'POST_CREATED') {
      const pid = getItemPostId(item);
      if (pid != null) postCreatedIds.add(pid);
    }
  }

  for (const item of uniqueItems) {
    if (item.actionType === 'FILE_UPLOADED') {
      const pid = getItemPostId(item);
      if (pid != null && postCreatedIds.has(pid)) {
        const list = extraFilesByPostId.get(pid) ?? [];
        const fileName = String(item.metadata?.target_title || '').trim();
        if (fileName && !list.some(a => a.file_name === fileName)) {
          list.push({ file_name: fileName, mime_type: item.metadata?.mime_type });
        }
        extraFilesByPostId.set(pid, list);
      }
    }
  }

  // Filtramos FILE_UPLOADED que ya quedaron embebidos en POST_CREATED
  const foldedItems = uniqueItems.filter(item => {
    if (item.actionType !== 'FILE_UPLOADED') return true;
    const pid = getItemPostId(item);
    return pid == null || !postCreatedIds.has(pid);
  });

  // 2. Construimos entradas agrupando comentarios del mismo hilo + día y solicitudes de cambio de la misma materia + día
  const normalized: NormalizedActivityItem[] = [];
  const commentClusterIndexByKey = new Map<string, number>();
  const exchangeClusterIndexByKey = new Map<string, number>();

  for (const item of foldedItems) {
    const base = buildSingleNormalizedItem(item);

    if (item.actionType === 'POST_CREATED' && base.postId != null) {
      const merged = [...base.attachments];
      for (const extra of extraFilesByPostId.get(base.postId) ?? []) {
        if (!merged.some(a => a.file_name === extra.file_name)) {
          merged.push(extra);
        }
      }
      base.attachments = merged;
      normalized.push(base);
      continue;
    }

    if (item.actionType === 'COMMENT_CREATED' && base.postId != null) {
      const clusterKey = `${base.dateKey}|${base.postId}`;
      const existingIdx = commentClusterIndexByKey.get(clusterKey);
      const commentQuote = base.quotePreview || base.targetTitle;
      const subEntry: ActivitySubEntry = {
        id: item.id,
        time: base.timeLabel,
        createdAt: item.createdAt,
        text: commentQuote,
        fullText: base.fullDetailBody || commentQuote,
        linkTo: base.linkTo,
      };

      if (existingIdx !== undefined) {
        const cluster = normalized[existingIdx];
        cluster.rawIds.push(item.id);
        cluster.subEntries.push(subEntry);
        const count = cluster.subEntries.length;
        cluster.actionVerb = `Comentaste ${count} veces en`;
        const earliestTime = cluster.subEntries[cluster.subEntries.length - 1].time;
        const latestTime = cluster.subEntries[0].time;
        cluster.fullDateLabel = earliestTime && latestTime && earliestTime !== latestTime
          ? `${formatFullDateLabel(cluster.createdAt).split(' · ')[0]} · ${earliestTime} a ${latestTime}`
          : cluster.fullDateLabel;
        cluster.fullDetailBody = cluster.subEntries[0].fullText || cluster.subEntries[0].text;
        continue;
      }

      base.subEntries = [subEntry];
      commentClusterIndexByKey.set(clusterKey, normalized.length);
      normalized.push(base);
      continue;
    }

    if (item.actionType === 'EXCHANGE_REQUEST_SENT' && base.subjectCode) {
      const clusterKey = `${base.dateKey}|${base.subjectCode}`;
      const existingIdx = exchangeClusterIndexByKey.get(clusterKey);
      const subEntry: ActivitySubEntry = {
        id: item.id,
        time: base.timeLabel,
        createdAt: item.createdAt,
        text: `${base.subjectCode} · ${base.targetTitle}`,
        linkTo: base.linkTo,
      };

      if (existingIdx !== undefined) {
        const cluster = normalized[existingIdx];
        cluster.rawIds.push(item.id);
        cluster.subEntries.push(subEntry);
        const count = cluster.subEntries.length;
        cluster.actionVerb = `Publicaste ${count} cambios de comisión en`;
        cluster.targetTitle = cluster.subjectName || cluster.subjectCode || 'Cambio de comisión';
        cluster.quotePreview = `${count} solicitudes registradas el mismo día`;
        cluster.fullDetailBody = `Publicaste ${count} solicitudes de cambio de comisión en ${cluster.subjectCode}${cluster.subjectName ? ` · ${cluster.subjectName}` : ''}:\n\n` +
          cluster.subEntries.map(se => `• ${se.time} hs: ${se.text}`).join('\n');
        continue;
      }

      base.subEntries = [subEntry];
      exchangeClusterIndexByKey.set(clusterKey, normalized.length);
      normalized.push(base);
      continue;
    }

    normalized.push(base);
  }

  return normalized;
}
