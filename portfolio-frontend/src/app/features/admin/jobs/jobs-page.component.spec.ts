import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { environment } from '../../../../environments/environment';
import { provideApi } from '../../../core/api';
import { MOCK_LATENCY_MS, mockApiInterceptor, resetMockApi } from '../../../core/mock/mock-api.interceptor';
import { analyse, verdict } from '../../../core/mock/mock-jobs';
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
