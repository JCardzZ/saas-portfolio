import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { finalize } from 'rxjs';

import { AdminJobCopilotService, JobFitVerdict, JobOffer, JobWorkMode } from '../../../core/api';
import { describeHttpError } from '../../../core/errors/http-error';
import { AlertComponent } from '../../../shared/ui/alert.component';
import { SkeletonComponent } from '../../../shared/ui/skeleton.component';

/** Lo mismo que valida el contrato (`JobOfferCaptureRequest`). */
export const MIN_OFFER_LENGTH = 80;
export const MAX_OFFER_LENGTH = 20_000;
const HTTP_URL = /^https?:\/\/[^\s/]+\.[^\s]+$/i;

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
 * guardarla. Privado del administrador (permiso `jobs:manage`). El servidor no abre el enlace de
 * la oferta ni entra en ningún portal: solo trabaja con el texto pegado.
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

  readonly form = inject(NonNullableFormBuilder).group({
    description: ['', [Validators.required, Validators.minLength(MIN_OFFER_LENGTH), Validators.maxLength(MAX_OFFER_LENGTH)]],
    sourceUrl: ['', [Validators.pattern(HTTP_URL), Validators.maxLength(2048)]],
  });
  readonly offers = signal<JobOffer[]>([]);
  readonly loading = signal(false);
  readonly analysing = signal(false);
  readonly error = signal<string | null>(null);
  /** Oferta desplegada y la que espera confirmación para borrarse. */
  readonly openId = signal<string | null>(null);
  readonly confirmingDelete = signal<string | null>(null);
  readonly deleting = signal<string | null>(null);
  /** Las mejores primero; a igual puntuación, la más reciente. */
  readonly sorted = computed(() =>
    [...this.offers()].sort((a, b) => b.fit.score - a.fit.score || b.createdAt.localeCompare(a.createdAt)),
  );

  ngOnInit(): void {
    this.load();
  }

  submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const { description, sourceUrl } = this.form.getRawValue();
    this.analysing.set(true);
    this.error.set(null);
    this.api
      .adminJobsPost({ description: description.trim(), ...(sourceUrl.trim() ? { sourceUrl: sourceUrl.trim() } : {}) })
      .pipe(finalize(() => this.analysing.set(false)))
      .subscribe({
        next: (offer) => {
          this.form.reset();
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
