/**
 * Solo aceptamos rutas internas de react-router ("/foros/p/1"). Cualquier otra cosa
 * (http://, //host, javascript:) se descarta: el asistente jamás debe sacar a la
 * persona de FIUBA Connect.
 */
export function isInternalRoute(route: string | undefined | null): route is string {
  return typeof route === 'string' && /^\/(?!\/)[^\s\\]*$/.test(route);
}
