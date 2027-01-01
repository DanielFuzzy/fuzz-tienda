import {
  Component,
  ElementRef,
  Injectable,
  afterRenderEffect,
  inject,
  signal,
  viewChild,
} from '@angular/core';

/** Something that can't be taken back, and what it means. The texts are already translated. */
export interface Question {
  title: string;
  detail?: string;
  /** Says what happens, such as "Delete". Never only "OK". */
  yes: string;
  no: string;
  /** Destroys something. */
  danger?: boolean;
}

interface Asked extends Question {
  answer: (yes: boolean) => void;
}

/** Asks before something that can't be taken back. One question at a time. */
@Injectable({ providedIn: 'root' })
export class Questions {
  private readonly current = signal<Asked | null>(null);
  readonly asked = this.current.asReadonly();

  ask(question: Question): Promise<boolean> {
    // Whoever asked before gets a no, so that nothing happens by mistake.
    this.answer(false);
    return new Promise((answer) => this.current.set({ ...question, answer }));
  }

  answer(yes: boolean): void {
    const asked = this.current();
    this.current.set(null);
    asked?.answer(yes);
  }
}

/** Shows the questions. Once, at the root of the application. */
@Component({
  selector: 'cv-questions',
  template: `
    <dialog
      #dialog
      aria-labelledby="question-title"
      aria-describedby="question-detail"
      (close)="questions.answer(false)"
    >
      @if (questions.asked(); as asked) {
        <h2 id="question-title">{{ asked.title }}</h2>
        <p id="question-detail">{{ asked.detail }}</p>
        <div class="actions">
          <button type="button" class="button" autofocus (click)="questions.answer(false)">
            {{ asked.no }}
          </button>
          <button
            type="button"
            class="button"
            [class.danger]="asked.danger"
            [class.primary]="!asked.danger"
            (click)="questions.answer(true)"
          >
            {{ asked.yes }}
          </button>
        </div>
      }
    </dialog>
  `,
  styles: `
    dialog {
      width: min(28rem, calc(100vw - 2rem));
      padding: 1.5rem;
      border: 1px solid var(--line);
      border-radius: 12px;
      background: var(--raised);
      color: var(--ink);
      overflow-wrap: anywhere;
    }
    dialog::backdrop {
      background: rgb(0 0 0 / 0.65);
    }
    p {
      margin: 0.75rem 0 1.5rem;
    }
    p:empty {
      margin: 0 0 1.25rem;
    }
    .actions {
      justify-content: flex-end;
    }
  `,
})
export class QuestionDialog {
  protected readonly questions = inject(Questions);
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  constructor() {
    afterRenderEffect(() => {
      const dialog = this.dialog().nativeElement;
      if (this.questions.asked()) {
        if (!dialog.open) {
          dialog.showModal();
        }
      } else if (dialog.open) {
        dialog.close();
      }
    });
  }
}
