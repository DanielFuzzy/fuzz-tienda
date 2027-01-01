import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { MessageBar } from './shared/messages';
import { QuestionDialog } from './shared/questions';

@Component({
  selector: 'cv-root',
  imports: [MessageBar, QuestionDialog, RouterOutlet],
  template: '<router-outlet /><cv-questions /><cv-messages />',
})
export class App {}
