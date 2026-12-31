/** Leaves the application for another website. In one place, so that tests can stay. */
export const leaving = { to: (url: string): void => window.location.assign(url) };

export function leaveTo(url: string): void {
  leaving.to(url);
}
