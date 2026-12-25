import { HttpErrorResponse } from '@angular/common/http';
import { fromServer, t } from '../../shared/i18n/i18n';

/** The parts of the backend's RFC 9457 problem details that the interface uses. */
interface Problem {
  code?: string;
  detail?: string;
  errors?: { field: string; message: string }[];
}

/** Turns any failure into a sentence that tells the owner what happened. */
export function describeError(error: unknown): string {
  if (!(error instanceof HttpErrorResponse)) {
    return t('Something went wrong. Try again.');
  }
  // The development proxy answers 502 to 504 when the backend is down.
  if (error.status === 0 || (error.status >= 502 && error.status <= 504)) {
    return t("The server can't be reached. Check your connection and try again.");
  }
  const problem = error.error as Problem | null;
  if (problem?.errors?.length) {
    return problem.errors.map((e) => `${e.field.split('.').at(-1)}: ${e.message}`).join('. ');
  }
  return problem?.detail ? fromServer(problem.detail) : t('Something went wrong. Try again.');
}

/** The stable machine-readable code of a failure, for the few cases that need their own handling. */
export function problemCode(error: unknown): string | null {
  return error instanceof HttpErrorResponse
    ? ((error.error as Problem | null)?.code ?? null)
    : null;
}
