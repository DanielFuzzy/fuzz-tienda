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

  /** One at a time is kinder to a phone connection, more are faster when all are waited for. */
  constructor(
    private readonly done: () => void,
    private readonly atOnce = 1,
  ) {}

  /** Empties the field, so that the same file can be chosen again. */
  add(kind: MediaKind, field: HTMLInputElement, send: Send): void {
    this.addFiles(kind, [...(field.files ?? [])], send);
    field.value = '';
  }

  addFiles(kind: MediaKind, files: File[], send: Send): void {
    const added = files.map((file) => ({ file, kind, percent: 0, error: null }));
    this.uploads.update((all) => [...all, ...added]);
    const waiting = [...added];
    for (let i = 0; i < this.atOnce; i++) {
      void this.sendInTurn(waiting, send);
    }
  }

  again(upload: Upload, send: Send): void {
    this.patch(upload.file, { percent: 0, error: null });
    void this.sendInTurn([upload], send);
  }

  dismiss(upload: Upload): void {
    this.uploads.update((all) => all.filter((other) => other.file !== upload.file));
  }

  private async sendInTurn(waiting: Upload[], send: Send): Promise<void> {
    for (let upload = waiting.shift(); upload; upload = waiting.shift()) {
      const { file } = upload;
      try {
        await send(upload, (percent) => this.patch(file, { percent }));
        this.dismiss(upload);
        this.done();
      } catch (error) {
        this.patch(file, { error: describeError(error) });
      }
    }
  }

  private patch(file: File, change: Partial<Upload>): void {
    this.uploads.update((all) =>
      all.map((upload) => (upload.file === file ? { ...upload, ...change } : upload)),
    );
  }
}
