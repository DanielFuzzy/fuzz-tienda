/** Three minutes are a long note, and still a small file. */
export const MAX_SECONDS = 180;

export const canRecord = (): boolean =>
  typeof MediaRecorder !== 'undefined' && !!navigator.mediaDevices?.getUserMedia;

/** One recording from the microphone. The browser asks the owner for permission first. */
export class VoiceRecorder {
  private constructor(
    private readonly stream: MediaStream,
    private readonly recorder: MediaRecorder,
    private readonly parts: Blob[],
  ) {}

  static async start(): Promise<VoiceRecorder> {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    try {
      // Enough for speech, and quick to send from a phone.
      const recorder = new MediaRecorder(stream, { audioBitsPerSecond: 32_000 });
      const parts: Blob[] = [];
      recorder.ondataavailable = (event) => parts.push(event.data);
      recorder.start();
      return new VoiceRecorder(stream, recorder, parts);
    } catch (error) {
      stream.getTracks().forEach((track) => track.stop());
      throw error;
    }
  }

  async finish(): Promise<Blob> {
    if (this.recorder.state !== 'inactive') {
      const stopped = new Promise((resolve) => (this.recorder.onstop = resolve));
      this.recorder.stop();
      await stopped;
    }
    this.release();
    // Chrome only knows the format of the recorder once some sound has arrived.
    const type = this.recorder.mimeType || this.parts[0]?.type || 'audio/webm';
    // "audio/webm;codecs=opus" says more than anybody needs.
    return new Blob(this.parts, { type: type.split(';')[0] });
  }

  /** Turns the microphone off and forgets what was said. */
  cancel(): void {
    if (this.recorder.state !== 'inactive') {
      this.recorder.stop();
    }
    this.release();
  }

  private release(): void {
    this.stream.getTracks().forEach((track) => track.stop());
  }
}
