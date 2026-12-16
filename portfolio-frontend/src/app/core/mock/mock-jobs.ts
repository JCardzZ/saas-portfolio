import { JobFitVerdict, JobOffer, JobOfferCaptureRequest, JobWorkMode } from '../api';

/**
 * Copiloto de empleo en modo demo. No hay IA: la «evaluación» busca en la oferta las competencias
 * del perfil por palabras clave, y su resumen lo dice. Las ofertas viven en memoria hasta recargar.
 */
const PROFILE_SKILLS = [
  'Java', 'Spring Boot', 'Spring Cloud', 'Apigee', 'API Gateway', 'OpenAPI', 'REST', 'SOAP', 'GraphQL', 'Microservicios',
  'Kafka', 'RabbitMQ', 'Docker', 'Kubernetes', 'AWS', 'Azure', 'GCP', 'OAuth2', 'JWT', 'PostgreSQL', 'Oracle', 'MongoDB',
  'Redis', 'CI/CD', 'Angular',
];
/** Términos que se buscan además del nombre, para ofertas en inglés. */
const ALIASES: Record<string, string[]> = {
  Microservicios: ['microservices', 'microservicios'],
  GCP: ['gcp', 'google cloud'],
  'CI/CD': ['ci/cd', 'continuous integration', 'integración continua'],
};
const RED_FLAGS: { pattern: RegExp; text: string }[] = [
  { pattern: /presencial|on-?site|in-office/i, text: 'Pide trabajo presencial' },
  { pattern: /ingl[eé]s nativo|native english/i, text: 'Pide inglés nativo' },
  { pattern: /por proyecto|freelance|contractor/i, text: 'Contrato por proyecto o freelance' },
];

let offers: JobOffer[] = [];
let nextId = 1;

export function resetMockJobs(): void {
  offers = [];
  nextId = 1;
}

export function mockJobs(method: string, id: string | undefined, body: unknown): { status: number; body?: unknown } {
  if (!id && method === 'GET') {
    return { status: 200, body: offers };
  }
  if (!id && method === 'POST') {
    return capture(body as JobOfferCaptureRequest | null);
  }
  const offer = offers.find((item) => item.id === id);
  if (!offer) {
    return problem(404, 'RESOURCE_NOT_FOUND', `Oferta con id '${id}' no encontrada`);
  }
  if (method === 'GET') {
    return { status: 200, body: offer };
  }
  if (method === 'DELETE') {
    offers = offers.filter((item) => item.id !== id);
    return { status: 204 };
  }
  return problem(404, 'RESOURCE_NOT_FOUND', 'Operación no simulada');
}

function capture(request: JobOfferCaptureRequest | null): { status: number; body?: unknown } {
  const description = (request?.description ?? '').trim();
  if (!description && request?.sourceUrl) {
    // Sin backend no hay quien lea el portal: no se inventa una oferta.
    return problem(400, 'VALIDATION_ERROR', 'En el modo demo no se leen enlaces: pega el texto de la oferta');
  }
  if (description.length < 80) {
    return problem(400, 'VALIDATION_ERROR', 'Pega el texto completo de la oferta (al menos 80 caracteres)');
  }
  const key = normalise(description);
  if (offers.some((offer) => normalise(offer.description) === key)) {
    return problem(400, 'VALIDATION_ERROR', 'Esta oferta ya está capturada');
  }
  const offer = analyse(`demo-job-${nextId++}`, description, request?.sourceUrl);
  offers = [offer, ...offers];
  return { status: 201, body: offer };
}

/** La evaluación simulada: qué competencias del perfil aparecen en la oferta y unos avisos por patrón. */
export function analyse(id: string, description: string, sourceUrl?: string): JobOffer {
  const text = description.toLowerCase();
  const requirements = PROFILE_SKILLS.filter((skill) => (ALIASES[skill] ?? [skill.toLowerCase()]).some((term) => text.includes(term)));
  const score = requirements.length === 0 ? 20 : Math.min(95, 40 + requirements.length * 8);
  const redFlags = RED_FLAGS.filter((flag) => flag.pattern.test(description)).map((flag) => flag.text);
  const firstLine = description.split('\n').map((line) => line.trim()).find(Boolean) ?? '';
  return {
    id,
    sourceUrl,
    title: firstLine.slice(0, 160) || 'Oferta sin título',
    workMode: workMode(text),
    requirements,
    fit: {
      score,
      verdict: verdict(score),
      summary: 'Evaluación simulada del modo demo: se buscan las competencias del perfil por palabras clave, sin IA.',
      matched: requirements.map((skill) => `${skill}: aparece en el perfil`),
      gaps: [],
      redFlags,
    },
    status: 'NEW',
    description,
    createdAt: new Date().toISOString(),
  };
}

/** La misma escala que el backend (`JobFitVerdict`). */
export function verdict(score: number): JobFitVerdict {
  return score >= 80 ? 'STRONG' : score >= 65 ? 'GOOD' : score >= 45 ? 'PARTIAL' : 'WEAK';
}

function workMode(text: string): JobWorkMode {
  if (/h[ií]brid|hybrid/.test(text)) return 'HYBRID';
  if (/remot|remote/.test(text)) return 'REMOTE';
  if (/presencial|on-?site/.test(text)) return 'ONSITE';
  return 'UNKNOWN';
}

function normalise(text: string): string {
  return text.replace(/\s+/g, ' ').trim().toLowerCase();
}

function problem(status: number, code: string, detail: string) {
  return { status, body: { status, code, detail, title: detail } };
}
