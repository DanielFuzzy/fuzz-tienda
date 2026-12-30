import {
  Component,
  ElementRef,
  computed,
  input,
  linkedSignal,
  output,
  viewChild,
} from '@angular/core';
import {
  FromServerPipe,
  LocalDatePipe,
  LocalNumberPipe,
  TranslatePipe,
  localNumber,
} from '../../shared/i18n/i18n';
import { soundName } from './sound-names';
import { FLAGS, RECORDING_STATUS, Recording, Said, Slot } from './sounds.api';
import { Waveform } from './waveform';

/** One recording with everything the owner can do about it. */
@Component({
  selector: 'cv-recording-card',
  imports: [FromServerPipe, LocalDatePipe, LocalNumberPipe, TranslatePipe, Waveform],
  templateUrl: './recording-card.html',
  styleUrl: './recording-card.scss',
})
export class RecordingCard {
  readonly recording = input.required<Recording>();
  readonly name = input.required<string>();
  readonly slots = input.required<Slot[]>();
  readonly readOnly = input(false);
  readonly disabled = input(false);

  readonly approve = output<string>();
  readonly reject = output<void>();
  /** Start and end in seconds. Null lets the app find them. */
  readonly again = output<[number | null, number | null]>();
  readonly describe = output<{ categoryId: string; said: Said }>();
  /** A link has stopped working. */
  readonly expired = output<void>();

  protected readonly statuses = RECORDING_STATUS;
  protected readonly flags = FLAGS;
  protected readonly soundName = soundName;
  protected readonly take = computed(() => this.recording().takes.at(0));
  protected readonly busy = computed(
    () => this.recording().status === 'QUEUED' || this.recording().status === 'PROCESSING',
  );
  protected readonly length = computed(() => this.recording().seconds ?? 1);
  protected readonly start = linkedSignal({
    source: () => this.take()?.id,
    computation: () => this.take()?.from ?? 0,
  });
  protected readonly end = linkedSignal({
    source: () => this.take()?.id,
    computation: () => this.take()?.to ?? this.length(),
  });
  protected readonly belongs = computed(() =>
    this.slots().some((slot) => slot.categoryId === this.recording().categoryId),
  );

  private readonly mic = viewChild.required<ElementRef<HTMLInputElement>>('mic');
  private readonly face = viewChild.required<ElementRef<HTMLInputElement>>('face');
  private readonly notes = viewChild.required<ElementRef<HTMLTextAreaElement>>('notes');
  private readonly category = viewChild.required<ElementRef<HTMLSelectElement>>('category');

  protected signed(db: number): string {
    return (db > 0 ? '+' : '') + localNumber(db, '1.1-1');
  }

  protected save(): void {
    const written = (field: ElementRef<{ value: string }>) =>
      field.nativeElement.value.trim() || null;
    this.describe.emit({
      categoryId: this.category().nativeElement.value,
      said: {
        microphone: written(this.mic()),
        audioInterface: written(this.face()),
        notes: written(this.notes()),
      },
    });
  }
}
