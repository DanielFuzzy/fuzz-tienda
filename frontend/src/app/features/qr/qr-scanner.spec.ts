import { ComponentFixture, TestBed } from '@angular/core/testing';
import { QrScanner } from './qr-scanner';

class Track extends EventTarget {
  readyState = 'live';

  stop(): void {
    this.readyState = 'ended';
  }

  /** What a phone does when another app takes the camera. */
  end(): void {
    this.readyState = 'ended';
    this.dispatchEvent(new Event('ended'));
  }
}

describe('QrScanner', () => {
  let fixture: ComponentFixture<QrScanner>;
  let page: HTMLElement;
  let tracks: Track[];
  let openCamera: ReturnType<typeof vi.fn>;

  beforeEach(async () => {
    tracks = [];
    openCamera = vi.fn(async () => {
      const track = new Track();
      tracks.push(track);
      return { getTracks: () => [track], getVideoTracks: () => [track] };
    });
    vi.stubGlobal('navigator', { ...navigator, mediaDevices: { getUserMedia: openCamera } });
    vi.spyOn(HTMLMediaElement.prototype, 'play').mockResolvedValue();
    fixture = TestBed.createComponent(QrScanner);
    page = fixture.nativeElement;
    fixture.autoDetectChanges();
    await shows('Hold the QR code inside the frame.');
  });

  afterEach(() => {
    fixture.destroy();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  const shows = (text: string) => vi.waitFor(() => expect(page.textContent).toContain(text));

  it('offers to start again when the camera stops', async () => {
    tracks[0].end();
    await shows('The camera has stopped.');
    page.querySelector<HTMLButtonElement>('button.primary')!.click();
    await shows('Hold the QR code inside the frame.');
    expect(openCamera).toHaveBeenCalledTimes(2);
    expect(page.textContent).not.toContain('The camera has stopped.');
  });

  it('goes on by itself after a visit to another app', async () => {
    document.dispatchEvent(new Event('visibilitychange'));
    await vi.waitFor(() => expect(HTMLMediaElement.prototype.play).toHaveBeenCalledTimes(2));
    expect(openCamera).toHaveBeenCalledTimes(1);

    tracks[0].readyState = 'ended';
    document.dispatchEvent(new Event('visibilitychange'));
    await vi.waitFor(() => expect(openCamera).toHaveBeenCalledTimes(2));
    await shows('Hold the QR code inside the frame.');
  });

  it('turns the camera off when it is closed', () => {
    fixture.destroy();
    expect(tracks.every((track) => track.readyState === 'ended')).toBe(true);
    document.dispatchEvent(new Event('visibilitychange'));
    expect(openCamera).toHaveBeenCalledTimes(1);
  });
});
