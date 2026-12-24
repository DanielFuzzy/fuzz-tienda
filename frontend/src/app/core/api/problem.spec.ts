import { HttpErrorResponse } from '@angular/common/http';
import { describeError } from './problem';

describe('describeError', () => {
  const failure = (status: number, error: unknown) => new HttpErrorResponse({ status, error });

  it('prefers field errors, then the detail', () => {
    const errors = [{ field: 'details.weightGrams', message: 'must be positive' }];
    expect(describeError(failure(400, { detail: 'x', errors }))).toBe(
      'weightGrams: must be positive',
    );
    expect(describeError(failure(409, { detail: 'Paiste is already in the catalog' }))).toBe(
      'Paiste is already in the catalog',
    );
  });

  it('explains an unreachable server', () => {
    expect(describeError(failure(0, null))).toContain("can't be reached");
    expect(describeError(failure(504, 'proxy error'))).toContain("can't be reached");
  });
});
