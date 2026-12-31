import { Component, computed, input, output } from '@angular/core';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { Offer, REASONS_AGAINST, REASONS_FOR, VerdictInput, VerdictReason } from './scout.api';

/**
 * Why a find is a good deal, or not. A reason counts as soon as it is pressed; the words and the
 * amount with the button. Nothing is filled in from the listing: this is only what the owner says.
 */
@Component({
  selector: 'cv-verdict-form',
  imports: [TranslatePipe],
  templateUrl: './verdict-form.html',
  styleUrl: './verdict-form.scss',
})
export class VerdictForm {
  readonly offer = input.required<Offer>();
  readonly busy = input(false);
  readonly changed = output<VerdictInput>();

  protected readonly verdict = computed(() => this.offer().verdict!);
  protected readonly reasons = computed(() => {
    const names: Partial<Record<VerdictReason, string>> = this.verdict().good
      ? REASONS_FOR
      : REASONS_AGAINST;
    return (Object.keys(names) as VerdictReason[]).map((key) => ({ key, name: names[key]! }));
  });
  protected readonly currency = computed(
    () => this.verdict().most?.currency ?? this.offer().price?.currency ?? 'USD',
  );

  protected toggle(reason: VerdictReason, item: string, most: string, currency: string): void {
    const before = this.verdict().reasons;
    const reasons = before.includes(reason)
      ? before.filter((each) => each !== reason)
      : [...before, reason];
    this.send(reasons, item, most, currency);
  }

  protected send(reasons: VerdictReason[], item: string, most: string, currency: string): void {
    this.changed.emit({
      good: this.verdict().good,
      reasons,
      item: item.trim() || null,
      most: most ? Number(most) : null,
      currency: most ? currency : null,
    });
  }
}
