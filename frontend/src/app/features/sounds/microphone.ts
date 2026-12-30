/** What a phone does for calls would ruin the sound of a cymbal. */
const AS_IT_IS: MediaTrackConstraints = {
  echoCancellation: false,
  noiseSuppression: false,
  autoGainControl: false,
  channelCount: { ideal: 2 },
};

/** As good as browsers record. */
const BITS_PER_SECOND = 256_000;

export interface Captured {
  file: File;
  /** What the browser calls the input, which can be nothing. Null for a file. */
  device: string | null;
}

/**
 * One recording of a cymbal. The browser asks for permission first, so this only happens after the
 * owner has pressed the button.
 */
export class Microphone {
  private readonly parts: Blob[] = [];
  private readonly recorder: MediaRecorder;
  private readonly meter: { context: AudioContext; analyser: AnalyserNode } | null;

  private constructor(
    private readonly stream: MediaStream,
    interrupted: () => void,
  ) {
    this.recorder = new MediaRecorder(stream, { audioBitsPerSecond: BITS_PER_SECOND });
    this.recorder.ondataavailable = (event) => {
      if (event.data.size) {
        this.parts.push(event.data);
      }
    };
    // Unplugged, taken by a call, or the permission was withdrawn.
    stream.getAudioTracks().forEach((track) => (track.onended = interrupted));
    this.meter = meterOf(stream);
    // In pieces, so that whatever happens, most of it is there.
    this.recorder.start(1000);
  }

  /**
   * @param deviceId one of {@link inputs}, or null for the usual one
   * @param interrupted when the input is gone. What was recorded until then can still be used
   */
  static async start(deviceId: string | null, interrupted: () => void): Promise<Microphone> {
    const audio = { ...AS_IT_IS, ...(deviceId ? { deviceId: { exact: deviceId } } : {}) };
    const stream = await navigator.mediaDevices.getUserMedia({ audio });
    try {
      return new Microphone(stream, interrupted);
    } catch (error) {
      stream.getTracks().forEach((track) => track.stop());
      throw error;
    }
  }

  /** Browsers only tell their names once the permission was given. */
  static async inputs(): Promise<MediaDeviceInfo[]> {
    const devices = await navigator.mediaDevices.enumerateDevices();
    return devices.filter((each) => each.kind === 'audioinput' && each.deviceId && each.label);
  }

  get device(): string {
    return this.stream.getAudioTracks()[0]?.label ?? '';
  }

  /** The loudest value right now, from 0 to 1. */
  level(): number {
    if (!this.meter) {
      return 0;
    }
    const samples = new Float32Array(this.meter.analyser.fftSize);
    this.meter.analyser.getFloatTimeDomainData(samples);
    return samples.reduce((most, each) => Math.max(most, Math.abs(each)), 0);
  }

  async finish(name: string): Promise<Captured> {
    const { device } = this;
    if (this.recorder.state !== 'inactive') {
      const stopped = new Promise((resolve) => (this.recorder.onstop = resolve));
      this.recorder.stop();
      await stopped;
    }
    this.release();
    const type = (this.recorder.mimeType || this.parts[0]?.type || 'audio/webm').split(';')[0];
    const extension = type.includes('mp4') ? 'm4a' : type.includes('ogg') ? 'ogg' : 'webm';
    return { file: new File(this.parts, `${name}.${extension}`, { type }), device };
  }

  cancel(): void {
    if (this.recorder.state !== 'inactive') {
      this.recorder.stop();
    }
    this.release();
  }

  private release(): void {
    this.stream.getTracks().forEach((track) => {
      track.onended = null;
      track.stop();
    });
    void this.meter?.context.close();
  }
}

/** Only for the display. The recording doesn't pass through it. */
function meterOf(stream: MediaStream): { context: AudioContext; analyser: AnalyserNode } | null {
  if (typeof AudioContext === 'undefined') {
    return null;
  }
  const context = new AudioContext();
  const analyser = context.createAnalyser();
  analyser.fftSize = 2048;
  context.createMediaStreamSource(stream).connect(analyser);
  return { context, analyser };
}
