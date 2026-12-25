import { signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { MediaKind } from './media.api';

export interface Upload {
  file: File;
  kind: MediaKind;
  percent: number;
  error: string | null;
}

type Send = (upload: Upload, progress: (percent: number) => void) => Promise<void>;

/** Files on their way. Finished ones disappear, failed ones stay with their reason. */
export class UploadQueue {
  readonly uploads = signal<Upload[]>([]);

  constructor(private readonly done: () => void) {}

  /** Empties the field, so that the same file can be chosen again. */
  add(kind: MediaKind, field: HTMLInputElement, send: Send): void {
    this.addFiles(kind, [...(field.files ?? [])], send);
    field.value = '';
  }

  addFiles(kind: MediaKind, files: File[], send: Send): void {
    const added = files.map((file) => ({ file, kind, percent: 0, error: null }));
    this.uploads.update((all) => [...all, ...added]);
    void this.sendInTurn(added, send);
  }

  again(upload: Upload, send: Send): void {
    this.patch(upload.file, { percent: 0, error: null });
    void this.sendInTurn([upload], send);
  }

  dismiss(upload: Upload): void {
    this.uploads.update((all) => all.filter((other) => other.file !== upload.file));
  }

  /** One at a time, which is kinder to a phone connection than all at once. */
  private async sendInTurn(uploads: Upload[], send: Send): Promise<void> {
    for (const upload of uploads) {
      try {
        await send(upload, (percent) => this.patch(upload.file, { percent }));
        this.dismiss(upload);
        this.done();
      } catch (error) {
        this.patch(upload.file, { error: describeError(error) });
      }
    }
  }

  private patch(file: File, change: Partial<Upload>): void {
    this.uploads.update((all) =>
      all.map((upload) => (upload.file === file ? { ...upload, ...change } : upload)),
    );
  }
}
