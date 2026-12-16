import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { environment } from '../../../../environments/environment';
import { provideApi } from '../../../core/api';
import { MOCK_LATENCY_MS, mockApiInterceptor, resetMockApi } from '../../../core/mock/mock-api.interceptor';
import { analyse, verdict } from '../../../core/mock/mock-jobs';
import { readableBoard } from './job-boards';
import { JobsPageComponent, canonicalJobUrl } from './jobs-page.component';

const OFFER = `Senior Backend Engineer (100 % remoto)
Buscamos experiencia con Java, Spring Boot, Apigee y Kafka, despliegue en Kubernetes sobre AWS o GCP
y APIs protegidas con OAuth2. Inglés B2.`;
const WEAK_OFFER = `Diseñador gráfico presencial en oficina central. Manejo de Photoshop, Illustrator y
dibujo a mano alzada. Se valoran conocimientos de fotografía de producto y maquetación editorial.`;

describe('copiloto de empleo (administración)', () => {
  beforeEach(() => {
    resetMockApi();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(withInterceptors([mockApiInterceptor])), provideApi(environment.apiBaseUrl)],
    });
  });

  function open(): { fixture: ComponentFixture<JobsPageComponent>; element: HTMLElement } {
    const fixture = TestBed.createComponent(JobsPageComponent);
    fixture.detectChanges();
    tick(MOCK_LATENCY_MS);
    fixture.detectChanges();
    return { fixture, element: fixture.nativeElement };
  }

  function analyseOffer(fixture: ComponentFixture<JobsPageComponent>, text: string, url = ''): void {
    const element: HTMLElement = fixture.nativeElement;
    const description = element.querySelector<HTMLTextAreaElement>('#job-description')!;
    description.value = text;
    description.dispatchEvent(new Event('input'));
    const link = element.querySelector<HTMLInputElement>('#job-url')!;
    link.value = url;
    link.dispatchEvent(new Event('input'));
    element.querySelector<HTMLFormElement>('[data-testid="job-form"]')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    tick(MOCK_LATENCY_MS);
    fixture.detectChanges();
  }

  it('analiza una oferta pegada, la muestra desplegada y enlaza al original sin abrirlo', fakeAsync(() => {
    const { fixture, element } = open();
    expect(element.textContent).toContain('Aún no has analizado ninguna oferta');

    analyseOffer(fixture, OFFER, 'https://www.linkedin.com/jobs/view/123');

    const card = element.querySelector('[data-job]')!;
    expect(card.textContent).toContain('Senior Backend Engineer');
    expect(card.textContent).toContain('Remoto');
    expect(element.querySelector('[data-testid="job-detail"]')!.textContent).toContain('Apigee');
    const link = card.querySelector<HTMLAnchorElement>('a[href="https://www.linkedin.com/jobs/view/123/"]')!;
    expect(link.target).toBe('_blank');
    expect(link.rel).toContain('noopener');
    // El formulario queda listo para la siguiente.
    expect(element.querySelector<HTMLTextAreaElement>('#job-description')!.value).toBe('');
  }));

  it('ordena por puntuación y avisa de la presencialidad', fakeAsync(() => {
    const { fixture, element } = open();
    analyseOffer(fixture, WEAK_OFFER);
    analyseOffer(fixture, OFFER);

    const titles = Array.from(element.querySelectorAll('[data-job] .font-medium')).map((title) => title.textContent!.trim());
    expect(titles[0]).toContain('Senior Backend Engineer');
    expect(element.textContent).toContain('1 aviso');
  }));

  it('no envía una oferta demasiado corta ni un enlace que no sea http', fakeAsync(() => {
    const { fixture, element } = open();
    analyseOffer(fixture, 'Backend Java');
    expect(element.textContent).toContain('Pega la oferta completa');

    analyseOffer(fixture, OFFER, 'javascript:alert(1)');
    expect(element.textContent).toContain('Debe ser una dirección http o https');
    expect(element.querySelectorAll('[data-job]').length).toBe(0);
  }));

  it('rechaza la misma oferta dos veces', fakeAsync(() => {
    const { fixture, element } = open();
    analyseOffer(fixture, OFFER);
    analyseOffer(fixture, `  ${OFFER.toUpperCase()}  `);

    expect(element.textContent).toContain('Esta oferta ya está capturada');
    expect(element.querySelectorAll('[data-job]').length).toBe(1);
  }));

  it('un enlace pegado donde va el texto pasa a su campo, acortado, y explica cómo copiar la oferta', fakeAsync(() => {
    const { fixture, element } = open();
    const description = element.querySelector<HTMLTextAreaElement>('#job-description')!;
    description.value = 'https://www.linkedin.com/jobs/search-results/?currentJobId=4500792686&eBP=CwEAAAGi&refId=9QsR';
    description.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    expect(element.querySelector<HTMLInputElement>('#job-url')!.value).toBe('https://www.linkedin.com/jobs/view/4500792686/');
    expect(description.value).toBe('');
    expect(element.querySelector('[data-testid="job-link-hint"]')!.textContent).toContain('falta el texto de la oferta');
  }));

  it('con un enlace de Greenhouse, Lever o Ashby el texto es opcional; en el modo demo lo dice en vez de inventar la oferta', fakeAsync(() => {
    const { fixture, element } = open();
    const link = element.querySelector<HTMLInputElement>('#job-url')!;
    link.value = 'https://job-boards.greenhouse.io/gitlab/jobs/8955474002';
    link.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    expect(element.querySelector('[data-testid="job-board-readable"]')!.textContent).toContain('Greenhouse');
    const button = element.querySelector<HTMLButtonElement>('[data-testid="job-form"] button[type="submit"]')!;
    expect(button.textContent).toContain('Leer y analizar oferta');

    element.querySelector<HTMLFormElement>('[data-testid="job-form"]')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    tick(MOCK_LATENCY_MS);
    fixture.detectChanges();
    expect(element.textContent).toContain('En el modo demo no se leen enlaces');
  }));

  it('un enlace de LinkedIn sin texto no se envía', fakeAsync(() => {
    const { fixture, element } = open();
    analyseOffer(fixture, '', 'https://www.linkedin.com/jobs/view/4500792686/');
    expect(element.textContent).toContain('o un enlace de Greenhouse, Lever, Ashby');
    expect(element.querySelector('[data-testid="job-board-readable"]')).toBeNull();
  }));

  it('pide confirmación antes de borrar', fakeAsync(() => {
    const { fixture, element } = open();
    analyseOffer(fixture, OFFER);

    const remove = () => {
      element.querySelector<HTMLButtonElement>('[data-testid="job-delete"]')!.click();
      fixture.detectChanges();
      tick(MOCK_LATENCY_MS);
      fixture.detectChanges();
    };
    remove();
    expect(element.querySelectorAll('[data-job]').length).toBe(1);
    expect(element.textContent).toContain('Confirmar: borrar');
    remove();
    expect(element.querySelectorAll('[data-job]').length).toBe(0);
  }));
});

describe('evaluación simulada del modo demo', () => {
  it('usa la misma escala que el backend y dice que no es IA', () => {
    expect([verdict(80), verdict(79), verdict(65), verdict(45), verdict(44)]).toEqual(['STRONG', 'GOOD', 'GOOD', 'PARTIAL', 'WEAK']);
    const offer = analyse('x', OFFER);
    expect(offer.fit.summary).toContain('sin IA');
    expect(offer.requirements).toContain('Apigee');
  });
});

describe('enlace de la oferta', () => {
  it('deja el enlace corto de LinkedIn y respeta los demás', () => {
    expect(canonicalJobUrl('https://www.linkedin.com/jobs/search-results/?currentJobId=4500792686&eBP=x&trackingId=y'))
      .toBe('https://www.linkedin.com/jobs/view/4500792686/');
    expect(canonicalJobUrl('https://www.linkedin.com/jobs/view/senior-backend-engineer-at-acme-4500792686/?trk=abc'))
      .toBe('https://www.linkedin.com/jobs/view/4500792686/');
    expect(canonicalJobUrl('https://empleos.ejemplo.com/oferta/77?ref=x')).toBe('https://empleos.ejemplo.com/oferta/77?ref=x');
    expect(canonicalJobUrl('https://www.linkedin.com/feed/')).toBe('https://www.linkedin.com/feed/');
    expect(canonicalJobUrl('no es un enlace')).toBe('no es un enlace');
  });
});

describe('portales que se leen solos', () => {
  it('reconoce las ofertas de Greenhouse, Lever y Ashby con las mismas reglas que el backend', () => {
    const uuid = 'ad208490-4052-4f91-a57e-433f2d1e484b';
    expect(readableBoard('https://job-boards.greenhouse.io/gitlab/jobs/8955474002')).toBe('Greenhouse');
    expect(readableBoard(`https://jobs.lever.co/leverdemo/${uuid}/apply`)).toBe('Lever');
    expect(readableBoard(`https://jobs.ashbyhq.com/Ashby/${uuid}`)).toBe('Ashby');
    for (const other of [
      'https://www.linkedin.com/jobs/view/4500792686/',
      'https://boards.greenhouse.io.evil.com/gitlab/jobs/1',
      'https://user@boards.greenhouse.io/gitlab/jobs/1',
      'https://boards.greenhouse.io:8443/gitlab/jobs/1',
      'https://boards.greenhouse.io/gitlab/jobs/abc',
      'https://jobs.lever.co/leverdemo/no-uuid',
      'no es un enlace',
    ]) {
      expect(readableBoard(other)).withContext(other).toBeNull();
    }
  });
});
