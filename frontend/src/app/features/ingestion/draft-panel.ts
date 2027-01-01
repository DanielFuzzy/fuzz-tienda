import { httpResource } from '@angular/common/http';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { Router } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { MediaApi, MediaItem, PICTURE_FILES } from '../media/media.api';
import { PhotoOrientationControl } from '../media/photo-orientation';
import { DraftLabel } from './draft-label';
import { EmailCard } from './email-card';
import { UploadList } from '../media/upload-list';
import { Upload, UploadQueue } from '../media/upload-queue';
import { watchProcessing } from '../media/watch-processing';
import { BatchApi } from './batch.api';
import { PendingScan } from './pending-scan';
import {
  CONDITION_FIELDS,
  CONFIDENCES,
  Decided,
  Decision,
  Draft,
  FIELDS,
  IngestionApi,
  MODEL_FIELDS,
  Proposal,
  ProposedField,
  describeValue,
} from './ingestion.api';
import { Questions } from '../../shared/questions';
import { FromServerPipe, TranslatePipe, t } from '../../shared/i18n/i18n';

const POLL_MILLISECONDS = 2000;

/** One line of the review. The parts of a model are decided together. */
interface Suggestion {
  label: string;
  value: string;
  parts: Proposal[];
}

/** The files of a cymbal that is not registered yet, and what they suggest about it. */
@Component({
  selector: 'cv-draft-panel',
  imports: [
    DraftLabel,
    EmailCard,
    FromServerPipe,
    PhotoOrientationControl,
    TranslatePipe,
    UploadList,
  ],
  templateUrl: './draft-panel.html',
  styleUrl: './draft-panel.scss',
})
export class DraftPanel {
  private readonly api = inject(IngestionApi);
  private readonly batches = inject(BatchApi);
  private readonly mediaApi = inject(MediaApi);
  private readonly questions = inject(Questions);
  private readonly router = inject(Router);

  private readonly pending = inject(PendingScan);

  readonly draft = input.required<Draft>();
  /** The batch it belongs to, if any. */
  readonly batch = input<string>();
  /** Decisions from an earlier visit. */
  readonly earlier = input<Decided>({});
  /** Whether the form has no value of the owner's own for this field. */
  readonly isEmpty = input<(field: ProposedField) => boolean>(() => true);
  /** The owner wants these values in the form. */
  readonly used = output<Proposal[]>();
  /** The draft has to be read again. */
  readonly changed = output<void>();

  protected readonly describeError = describeError;
  protected readonly confidences = CONFIDENCES;
  protected readonly fields = FIELDS;
  protected readonly describeValue = describeValue;
  protected readonly pictureFiles = PICTURE_FILES;
  protected readonly evidenceFiles = `application/pdf,.pdf,${PICTURE_FILES}`;

  protected readonly files = httpResource<MediaItem[]>(
    () => `/api/ingestions/${this.draft().id}/files`,
  );
  protected readonly items = () => (this.files.hasValue() ? this.files.value() : []);
  protected readonly queue = new UploadQueue(() => this.files.reload());
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly discarding = signal(false);
  private readonly now = signal<Decided>({});
  readonly decided = computed<Decided>(() => ({ ...this.earlier(), ...this.now() }));
  /** Photos came from the scan button, so the analysis starts as soon as they have arrived. */
  private readonly scanning = signal(false);
  private lastRefresh = 0;

  /** What the owner decided about the QR label. */
  readonly label = viewChild(DraftLabel);

  readonly hasEvidence = computed(() => this.items().some((item) => item.kind === 'EVIDENCE'));
  readonly uploading = computed(() => this.queue.uploads().some((upload) => !upload.error));

  protected readonly analyzing = computed(() => this.draft().status === 'ANALYZING');
  protected readonly preparing = computed(() =>
    this.items().some((item) => item.status === 'PROCESSING'),
  );
  protected readonly photos = computed(() => this.items().filter((item) => item.kind === 'PHOTO'));
  protected readonly undecided = computed(() =>
    this.suggestions().filter((each) => !this.stateOf(each)),
  );
  protected readonly suggestions = computed<Suggestion[]>(() => {
    const all = this.draft().proposals;
    const model = MODEL_FIELDS.map((field) => all.find((each) => each.field === field)).filter(
      (each) => each !== undefined,
    );
    const others = all
      .filter((each) => !model.includes(each))
      .map((each) => ({ label: FIELDS[each.field], value: describeValue(each), parts: [each] }));
    return model.length
      ? [{ label: t('Model'), value: model.map(describeValue).join(' '), parts: model }, ...others]
      : others;
  });

  constructor() {
    watchProcessing(this.items, () => this.files.reload());
    effect((onCleanup) => {
      if (this.analyzing()) {
        const timer = setInterval(() => this.changed.emit(), POLL_MILLISECONDS);
        onCleanup(() => {
          clearInterval(timer);
          // The analysis may have picked the main picture.
          this.files.reload();
        });
      }
    });
    effect(() => {
      const photos = this.pending.take(this.draft().id);
      if (photos.length) {
        this.scanning.set(true);
        untracked(() => this.queue.addFiles('PHOTO', photos, this.send));
      }
    });
    effect(() => {
      const arrived =
        this.files.hasValue() &&
        !this.files.isLoading() &&
        !this.queue.uploads().length &&
        !this.preparing() &&
        this.items().length > 0;
      if (this.scanning() && arrived) {
        this.scanning.set(false);
        if (untracked(this.draft).analyst.available) {
          void untracked(() => this.analyze(''));
        }
      }
    });
    effect(() => {
      const { status, proposals } = this.draft();
      const untouched = !proposals.some((each) => this.decided()[each.id]);
      if (status === 'ANALYZED' && proposals.length && untouched) {
        untracked(() => this.prefill());
      }
    });
  }

  /** What became of every suggestion the owner looked at. The form knows the final values. */
  decisions(finalValue: (field: ProposedField, suggested: string) => string | null): Decision[] {
    return this.draft()
      .proposals.filter((each) => this.decided()[each.id])
      .map((each) => ({
        proposalId: each.id,
        finalValue: this.decided()[each.id] === 'used' ? finalValue(each.field, each.value) : null,
      }));
  }

  protected readonly send = (upload: Upload, progress: (percent: number) => void) =>
    this.mediaApi.uploadToDraft(this.draft().id, upload.kind, upload.file, progress);

  protected stateOf(suggestion: Suggestion): 'used' | 'ignored' | undefined {
    return this.decided()[suggestion.parts[0].id];
  }

  protected use(suggestion: Suggestion): void {
    this.useAll([suggestion]);
  }

  /** The rest at once, also what is uncertain. What the owner has typed stays. */
  protected useRest(): void {
    this.useAll(this.fillable(this.undecided()));
  }

  /** What is clear or likely. Sources that disagree and the condition wait for the owner. */
  private prefill(): void {
    const likely = this.suggestions().filter((each) =>
      each.parts.some((part) => part.confidence !== 'LOW'),
    );
    const agreed = likely.filter(
      (each) => likely.filter((other) => other.parts[0].field === each.parts[0].field).length === 1,
    );
    this.useAll(
      this.fillable(agreed).filter((each) => !CONDITION_FIELDS.includes(each.parts[0].field)),
    );
  }

  /** Leaves out what would replace something, be it typed or suggested just before. */
  private fillable(suggestions: Suggestion[]): Suggestion[] {
    const taken = new Set<ProposedField>();
    return suggestions.filter(({ parts: [first] }) => {
      const free =
        first.field === 'DEFECT' || (!taken.has(first.field) && this.isEmpty()(first.field));
      taken.add(first.field);
      return free;
    });
  }

  private useAll(suggestions: Suggestion[]): void {
    if (suggestions.length) {
      suggestions.forEach((each) => this.decide(each, 'used'));
      this.used.emit(suggestions.flatMap((each) => each.parts));
    }
  }

  protected ignore(suggestion: Suggestion): void {
    this.decide(suggestion, 'ignored');
  }

  protected sourceOf(proposal: Proposal): string {
    return proposal.mediaId
      ? (this.items().find((item) => item.id === proposal.mediaId)?.fileName ?? t('A removed file'))
      : this.draft().email
        ? t('Text of the email')
        : t('Text of the listing');
  }

  protected linkOf(item: MediaItem): string {
    return item.links.detail ?? item.links.original ?? item.links.download;
  }

  /** Links expire, so a preview that fails to load gets one new set of links. */
  protected refreshLinks(): void {
    if (Date.now() - this.lastRefresh > 30_000) {
      this.lastRefresh = Date.now();
      this.files.reload();
    }
  }

  protected async analyze(text: string): Promise<void> {
    await this.run(() => this.api.analyze(this.draft().id, text.trim() || null));
    this.changed.emit();
  }

  protected async makeMain(item: MediaItem): Promise<void> {
    await this.run(() => this.mediaApi.chooseAsCover(item.id));
    this.files.reload();
  }

  protected async remove(item: MediaItem): Promise<void> {
    const sure = await this.questions.ask({
      title: t('Remove {0}?', item.fileName),
      yes: t('Remove'),
      no: t('Keep it'),
      danger: true,
    });
    if (!sure) {
      return;
    }
    await this.run(() => this.mediaApi.remove(item.id));
    this.files.reload();
  }

  protected discard(): Promise<void> {
    return this.run(async () => {
      const batch = this.batch();
      if (batch) {
        await this.batches.removeDraft(batch, this.draft().id);
        await this.router.navigate(['/scan', batch]);
      } else {
        await this.api.discard(this.draft().id);
        await this.router.navigate(['/scan']);
      }
    });
  }

  private decide(suggestion: Suggestion, decision: 'used' | 'ignored'): void {
    this.now.update((all) => ({
      ...all,
      ...Object.fromEntries(suggestion.parts.map((part) => [part.id, decision])),
    }));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
