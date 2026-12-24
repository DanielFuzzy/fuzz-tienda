import { Component, OnInit, input, output } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MediaDetails, MediaItem } from './media.api';

/** What the owner says about a photo or recording. The panel that shows it does the saving. */
@Component({
  selector: 'cv-media-details-form',
  imports: [ReactiveFormsModule],
  template: `
    <form [formGroup]="form" (ngSubmit)="submit()">
      <div class="fields">
        <div class="field wide">
          <label for="media-caption">Caption</label>
          <input id="media-caption" formControlName="caption" maxlength="500" />
        </div>
        <div class="field">
          <label for="media-date">{{
            item().kind === 'RECORDING' ? 'Recorded on' : 'Taken on'
          }}</label>
          <input id="media-date" type="date" formControlName="takenOn" />
        </div>
        @if (item().kind === 'RECORDING') {
          <div class="field">
            <label for="media-technique">Playing technique</label>
            <input
              id="media-technique"
              formControlName="technique"
              maxlength="200"
              placeholder="Stick tip on the bow"
            />
          </div>
          <div class="field">
            <label for="media-microphone">Microphone</label>
            <input id="media-microphone" formControlName="microphone" maxlength="200" />
          </div>
          <div class="field">
            <label for="media-distance">Distance</label>
            <input
              id="media-distance"
              formControlName="distance"
              maxlength="200"
              placeholder="50 cm above"
            />
          </div>
          <div class="field">
            <label for="media-room">Room</label>
            <input id="media-room" formControlName="room" maxlength="200" />
          </div>
        }
      </div>
      <div class="actions">
        <button class="button primary" [disabled]="busy()">Save details</button>
        <button type="button" class="button" (click)="cancelled.emit()">Cancel</button>
      </div>
    </form>
  `,
  styles: `
    .actions {
      margin-top: 1.25rem;
    }
  `,
})
export class MediaDetailsForm implements OnInit {
  readonly item = input.required<MediaItem>();
  readonly busy = input(false);
  readonly saved = output<MediaDetails>();
  readonly cancelled = output<void>();

  protected readonly form = new FormGroup({
    caption: new FormControl<string | null>(null),
    takenOn: new FormControl<string | null>(null),
    microphone: new FormControl<string | null>(null),
    distance: new FormControl<string | null>(null),
    room: new FormControl<string | null>(null),
    technique: new FormControl<string | null>(null),
  });

  ngOnInit(): void {
    this.form.setValue({ ...this.item().details });
  }

  protected submit(): void {
    const value = this.form.getRawValue();
    this.saved.emit({ ...value, takenOn: value.takenOn || null });
  }
}
