import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { AbstractControl, NonNullableFormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { finalize } from 'rxjs';

import { AdminJobCopilotService, JobFitVerdict, JobOffer, JobWorkMode } from '../../../core/api';
import { describeHttpError } from '../../../core/errors/http-error';
import { AlertComponent } from '../../../shared/ui/alert.component';
import { SkeletonComponent } from '../../../shared/ui/skeleton.component';
import { READABLE_BOARDS, readableBoard } from './job-boards';

/** Lo mismo que valida el contrato (`JobOfferCaptureRequest`). */
export const MIN_OFFER_LENGTH = 80;
export const MAX_OFFER_LENGTH = 20_000;
const HTTP_URL = /^https?:\/\/[^\s/]+\.[^\s]+$/i;

/**
 * El enlace de una oferta de LinkedIn en su forma corta. Los de una búsqueda llevan la oferta en
 * `currentJobId` y cientos de caracteres de seguimiento; los de la oferta, en `/jobs/view/<id>`.
 * Cualquier otro enlace se deja tal cual.
 */
export function canonicalJobUrl(raw: string): string {
  const value = raw.trim();
  try {
    const url = new URL(value);
    if (!/(^|\.)linkedin\.com$/i.test(url.hostname)) {
      return value;
    }
    const id = url.searchParams.get('currentJobId') ?? /\/jobs\/view\/(?:[^/]*-)?(\d+)/.exec(url.pathname)?.[1];
    return id && /^\d+$/.test(id) ? `https://www.linkedin.com/jobs/view/${id}/` : value;
  } catch {
    return value;
  }
}

/** Hace falta el texto de la oferta, salvo que el enlace sea de un portal que el servidor sabe leer. */
function textOrReadableLink(group: AbstractControl): ValidationErrors | null {
  const description = String(group.get('description')?.value ?? '').trim();
  return description || readableBoard(String(group.get('sourceUrl')?.value ?? '')) ? null : { needsText: true };
}

export const VERDICT_LABEL: Record<JobFitVerdict, string> = {
  STRONG: 'Encaje alto',
  GOOD: 'Buen encaje',
  PARTIAL: 'Encaje parcial',
  WEAK: 'Encaje bajo',
};
export const WORK_MODE_LABEL: Record<JobWorkMode, string> = {
  REMOTE: 'Remoto',
  HYBRID: 'Híbrido',
  ONSITE: 'Presencial',
  UNKNOWN: 'Modalidad sin indicar',
};

/**
 * Copiloto de empleo, fase 1: pegar una oferta, que la IA la evalúe frente a la trayectoria y
 * guardarla. Privado del administrador (permiso `jobs:manage`). Con un enlace de Greenhouse, Lever
 * o Ashby basta el enlace: el servidor lee la oferta de la API pública de ese portal. LinkedIn y el
 * resto no se leen nunca: hace falta pegar el texto.
 */
@Component({
  selector: 'app-jobs-page',
  imports: [ReactiveFormsModule, DatePipe, AlertComponent, SkeletonComponent],
  templateUrl: './jobs-page.component.html',
  styles: `
    .score {
      display: grid; place-items: center; flex: none; width: 3rem; height: 3rem; border-radius: 999px;
      font-weight: 700; font-variant-numeric: tabular-nums; border: 3px solid currentColor; background: #fff;
    }
    .verdict { border-radius: 999px; padding: 0.125rem 0.5rem; font-weight: 600; }
    [data-verdict='STRONG'] { color: #047857; }
    [data-verdict='GOOD'] { color: #0369a1; }
    [data-verdict='PARTIAL'] { color: #b45309; }
    [data-verdict='WEAK'] { color: #64748b; }
    .verdict[data-verdict='STRONG'] { background: #ecfdf5; }
    .verdict[data-verdict='GOOD'] { background: #f0f9ff; }
    .verdict[data-verdict='PARTIAL'] { background: #fffbeb; }
    .verdict[data-verdict='WEAK'] { background: #f1f5f9; }
    .point { position: relative; padding-left: 1.25rem; overflow-wrap: anywhere; }
    .point::before { position: absolute; left: 0; font-weight: 700; }
    .point-ok::before { content: '✓'; color: #047857; }
    .point-gap::before { content: '–'; color: #64748b; }
    .point-flag::before { content: '!'; color: #b45309; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class JobsPageComponent implements OnInit {
  private readonly api = inject(AdminJobCopilotService);

  readonly minLength = MIN_OFFER_LENGTH;
  readonly maxLength = MAX_OFFER_LENGTH;
  readonly verdictLabel = VERDICT_LABEL;
  readonly workModeLabel = WORK_MODE_LABEL;

  readonly boards = READABLE_BOARDS.join(', ');
  readonly form = inject(NonNullableFormBuilder).group({
    description: ['', [Validators.minLength(MIN_OFFER_LENGTH), Validators.maxLength(MAX_OFFER_LENGTH)]],
    sourceUrl: ['', [Validators.pattern(HTTP_URL), Validators.maxLength(2048)]],
  }, { validators: textOrReadableLink });
  private readonly url = toSignal(this.form.controls.sourceUrl.valueChanges, { initialValue: '' });
  private readonly text = toSignal(this.form.controls.description.valueChanges, { initialValue: '' });
  /** El portal del enlace, si el servidor sabe leerlo. */
  readonly board = computed(() => readableBoard(this.url()));
  /** Sin texto y con un enlace legible, el botón lee la oferta del portal. */
  readonly readsFromBoard = computed(() => !!this.board() && !this.text().trim());
  readonly offers = signal<JobOffer[]>([]);
  readonly loading = signal(false);
  readonly analysing = signal(false);
  readonly error = signal<string | null>(null);
  /** Oferta desplegada y la que espera confirmación para borrarse. */
  readonly openId = signal<string | null>(null);
  readonly confirmingDelete = signal<string | null>(null);
  readonly deleting = signal<string | null>(null);
  /** Se pegó un enlace donde va el texto: se pasa a su campo y, si no se puede leer, se explica cómo copiar la oferta. */
  readonly pastedLink = signal(false);
  /** Las mejores primero; a igual puntuación, la más reciente. */
  readonly sorted = computed(() =>
    [...this.offers()].sort((a, b) => b.fit.score - a.fit.score || b.createdAt.localeCompare(a.createdAt)),
  );

  ngOnInit(): void {
    this.load();
  }

  /** Un enlace pegado en el cuadro del texto no se puede analizar: va al campo del enlace. */
  onDescriptionInput(): void {
    const value = this.form.controls.description.value.trim();
    if (HTTP_URL.test(value) && !/\s/.test(value)) {
      this.form.controls.sourceUrl.setValue(canonicalJobUrl(value));
      this.form.controls.description.setValue('');
      this.pastedLink.set(true);
    }
  }

  tidyUrl(): void {
    const control = this.form.controls.sourceUrl;
    if (control.value.trim()) {
      control.setValue(canonicalJobUrl(control.value));
    }
  }

  submit(): void {
    this.tidyUrl();
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const { description, sourceUrl } = this.form.getRawValue();
    this.analysing.set(true);
    this.error.set(null);
    this.api
      .adminJobsPost({
        ...(description.trim() ? { description: description.trim() } : {}),
        ...(sourceUrl.trim() ? { sourceUrl: sourceUrl.trim() } : {}),
      })
      .pipe(finalize(() => this.analysing.set(false)))
      .subscribe({
        next: (offer) => {
          this.form.reset();
          this.pastedLink.set(false);
          this.offers.update((offers) => [offer, ...offers]);
          this.openId.set(offer.id);
        },
        error: (error: unknown) => this.error.set(describeHttpError(error)),
      });
  }

  toggle(offer: JobOffer): void {
    this.confirmingDelete.set(null);
    this.openId.update((id) => (id === offer.id ? null : offer.id));
  }

  remove(offer: JobOffer): void {
    if (this.confirmingDelete() !== offer.id) {
      this.confirmingDelete.set(offer.id);
      return;
    }
    this.deleting.set(offer.id);
    this.error.set(null);
    this.api
      .adminJobsIdDelete(offer.id)
      .pipe(finalize(() => this.deleting.set(null)))
      .subscribe({
        next: () => {
          this.offers.update((offers) => offers.filter((item) => item.id !== offer.id));
          this.confirmingDelete.set(null);
        },
        error: (error: unknown) => this.error.set(describeHttpError(error)),
      });
  }

  private load(): void {
    this.loading.set(true);
    this.api
      .adminJobsGet()
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (offers) => this.offers.set(offers),
        error: (error: unknown) => this.error.set(describeHttpError(error)),
      });
  }
}
