/**
 * Portales cuyas ofertas lee el servidor a partir del enlace, con las mismas reglas que
 * `JobBoardLink` en el backend (que es quien decide): dominio exacto, sin usuario ni puerto, y la
 * empresa y el id con su forma. Aquí solo sirve para avisar antes de enviar.
 */
export type ReadableBoard = 'Greenhouse' | 'Lever' | 'Ashby';

const COMPANY = /^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$/;
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const GREENHOUSE_HOSTS = new Set(['boards.greenhouse.io', 'job-boards.greenhouse.io']);
const GREENHOUSE_PATH = /^\/([^/]+)\/jobs\/([^/]+)\/?$/;
const COMPANY_UUID_PATH = /^\/([^/]+)\/([^/]+)(?:\/(?:apply|application))?\/?$/;

export const READABLE_BOARDS: readonly ReadableBoard[] = ['Greenhouse', 'Lever', 'Ashby'];

export function readableBoard(raw: string): ReadableBoard | null {
  let url: URL;
  try {
    url = new URL(raw.trim());
  } catch {
    return null;
  }
  if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password || url.port) {
    return null;
  }
  const host = url.hostname.toLowerCase();
  const path = decodeURIComponent(url.pathname);
  if (GREENHOUSE_HOSTS.has(host)) {
    const [, company, id] = GREENHOUSE_PATH.exec(path) ?? [];
    return company && COMPANY.test(company) && /^\d{1,20}$/.test(id) ? 'Greenhouse' : null;
  }
  const board: ReadableBoard | null = host === 'jobs.lever.co' ? 'Lever' : host === 'jobs.ashbyhq.com' ? 'Ashby' : null;
  if (!board) {
    return null;
  }
  const [, company, id] = COMPANY_UUID_PATH.exec(path) ?? [];
  return company && COMPANY.test(company) && UUID.test(id ?? '') ? board : null;
}
