import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { Router } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { MediaApi, MediaItem, PICTURE_FILES } from '../media/media.api';
import { UploadList } from '../media/upload-list';
import { Upload, UploadQueue } from '../media/upload-queue';
import { watchProcessing } from '../media/watch-processing';
import {
  CONFIDENCES,
  Decision,
  Draft,
  FIELDS,
  IngestionApi,
  MODEL_FIELDS,
  Proposal,
  ProposedField,
  describeValue,
} from './ingestion.api';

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
  imports: [UploadList],
  templateUrl: './draft-panel.html',
  styleUrl: './draft-panel.scss',
})
export class DraftPanel {
  private readonly api = inject(IngestionApi);
  private readonly mediaApi = inject(MediaApi);
  private readonly router = inject(Router);

  readonly draft = input.required<Draft>();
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
  private readonly decided = signal<ReadonlyMap<string, 'used' | 'ignored'>>(new Map());
  private lastRefresh = 0;

  readonly hasEvidence = computed(() => this.items().some((item) => item.kind === 'EVIDENCE'));
  readonly uploading = computed(() => this.queue.uploads().some((upload) => !upload.error));

  protected readonly analyzing = computed(() => this.draft().status === 'ANALYZING');
  protected readonly preparing = computed(() =>
    this.items().some((item) => item.status === 'PROCESSING'),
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
      ? [{ label: 'Model', value: model.map(describeValue).join(' '), parts: model }, ...others]
      : others;
  });

  constructor() {
    watchProcessing(this.items, () => this.files.reload());
    effect((onCleanup) => {
      if (this.analyzing()) {
        const timer = setInterval(() => this.changed.emit(), POLL_MILLISECONDS);
        onCleanup(() => clearInterval(timer));
      }
    });
  }

  /** What became of every suggestion the owner looked at. The form knows the final values. */
  decisions(finalValue: (field: ProposedField, suggested: string) => string | null): Decision[] {
    return this.draft()
      .proposals.filter((each) => this.decided().has(each.id))
      .map((each) => ({
        proposalId: each.id,
        finalValue:
          this.decided().get(each.id) === 'used' ? finalValue(each.field, each.value) : null,
      }));
  }

  protected readonly send = (upload: Upload, progress: (percent: number) => void) =>
    this.mediaApi.uploadToDraft(this.draft().id, upload.kind, upload.file, progress);

  protected stateOf(suggestion: Suggestion): 'used' | 'ignored' | undefined {
    return this.decided().get(suggestion.parts[0].id);
  }

  protected use(suggestion: Suggestion): void {
    this.decide(suggestion, 'used');
    this.used.emit(suggestion.parts);
  }

  protected ignore(suggestion: Suggestion): void {
    this.decide(suggestion, 'ignored');
  }

  protected sourceOf(proposal: Proposal): string {
    return proposal.mediaId
      ? (this.items().find((item) => item.id === proposal.mediaId)?.fileName ?? 'A removed file')
      : 'Text of the listing';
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

  protected async remove(item: MediaItem): Promise<void> {
    await this.run(() => this.mediaApi.remove(item.id));
    this.files.reload();
  }

  protected discard(): Promise<void> {
    return this.run(async () => {
      await this.api.discard(this.draft().id);
      await this.router.navigate(['/register']);
    });
  }

  private decide(suggestion: Suggestion, decision: 'used' | 'ignored'): void {
    this.decided.update((all) => {
      const next = new Map(all);
      suggestion.parts.forEach((part) => next.set(part.id, decision));
      return next;
    });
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
