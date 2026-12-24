import { TestBed } from '@angular/core/testing';
import { Distribution } from './distribution';

describe('Distribution', () => {
  it('folds the smallest categories together without losing any cymbal', async () => {
    const fixture = TestBed.createComponent(Distribution);
    fixture.componentRef.setInput('heading', 'By manufacturer');
    fixture.componentRef.setInput(
      'rows',
      [10, 9, 8, 7, 6, 5, 4, 3, 2].map((count) => ({ label: `Brand ${count}`, count })),
    );
    await fixture.whenStable();

    const rows = [...(fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr')];
    expect(rows).toHaveLength(8);
    expect(rows.at(-1)!.textContent).toContain('All others');
    expect(rows.at(-1)!.textContent).toContain('5');
    expect(rows[0].querySelector<HTMLElement>('.bar')!.style.width).toBe('100%');
  });
});
