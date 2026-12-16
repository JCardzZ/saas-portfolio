import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { finalize } from 'rxjs';

import { AuthService } from '../../../core/auth/auth.service';
import { runtimeConfig } from '../../../core/config/runtime-config';
import { describeHttpError } from '../../../core/errors/http-error';
import { AlertComponent } from '../../../shared/ui/alert.component';

const DEFAULT_RETURN_URL = '/admin';

/**
 * En modo demo cualquier dato entra (el login es simulado), así que el formulario llega relleno
 * para no escribirlo cada vez. Son datos de ejemplo, no credenciales: contra el backend real el
 * formulario empieza vacío.
 */
export const DEMO_LOGIN = { email: 'demo@example.com', password: 'contrasena-demo-123', clientId: 'admin-ui', clientSecret: 'demo-secret' } as const;

@Component({
    selector: 'app-login',
    imports: [ReactiveFormsModule, AlertComponent],
    templateUrl: './login.component.html',
    changeDetection: ChangeDetectionStrategy.OnPush
})
export class LoginComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  private readonly forms = inject(NonNullableFormBuilder);
  /** Una persona entra con su correo; el cliente de máquina, con su id y su secreto. */
  readonly mode = signal<'user' | 'client'>('user');
  private readonly demo = runtimeConfig.mockMode;
  readonly userForm = this.forms.group({
    email: [this.demo ? DEMO_LOGIN.email : '', [Validators.required, Validators.email]],
    password: [this.demo ? DEMO_LOGIN.password : '', Validators.required],
  });
  readonly form = this.forms.group({
    clientId: [this.demo ? DEMO_LOGIN.clientId : '', Validators.required],
    clientSecret: [this.demo ? DEMO_LOGIN.clientSecret : '', Validators.required],
  });
  readonly submitting = signal(false);
  readonly error = signal<string | null>(null);

  choose(mode: 'user' | 'client'): void {
    this.mode.set(mode);
    this.error.set(null);
  }

  submit(): void {
    const form = this.mode() === 'user' ? this.userForm : this.form;
    if (form.invalid) {
      form.markAllAsTouched();
      return;
    }
    const { email, password } = this.userForm.getRawValue();
    const { clientId, clientSecret } = this.form.getRawValue();
    this.submitting.set(true);
    this.error.set(null);
    (this.mode() === 'user' ? this.auth.loginUser(email, password) : this.auth.login(clientId, clientSecret))
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => void this.router.navigateByUrl(this.returnUrl()),
        error: (error: unknown) => this.error.set(describeHttpError(error)),
      });
  }

  // Solo rutas internas: evita que un enlace manipulado redirija fuera de la aplicación.
  private returnUrl(): string {
    const requested = this.route.snapshot.queryParamMap.get('returnUrl');
    return requested?.startsWith('/') && !requested.startsWith('//') ? requested : DEFAULT_RETURN_URL;
  }
}
