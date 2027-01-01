/** Google Identity Services: the script behind the "Continue with Google" button. */

export const GOOGLE_SCRIPT = 'https://accounts.google.com/gsi/client';

interface CredentialResponse {
  credential?: string;
}

export interface GoogleAccountsId {
  initialize(options: {
    client_id: string;
    callback: (response: CredentialResponse) => void;
    ux_mode?: 'popup' | 'redirect';
    auto_select?: boolean;
    context?: 'signin' | 'signup' | 'use';
  }): void;
  renderButton(
    parent: HTMLElement,
    options: {
      type?: 'standard' | 'icon';
      theme?: 'outline' | 'filled_blue' | 'filled_black';
      size?: 'large' | 'medium' | 'small';
      text?: 'signin_with' | 'signup_with' | 'continue_with' | 'signin';
      shape?: 'rectangular' | 'pill';
      logo_alignment?: 'left' | 'center';
      width?: number;
      locale?: string;
    },
  ): void;
}

declare global {
  interface Window {
    google?: { accounts?: { id?: GoogleAccountsId } };
  }
}

let loading: Promise<GoogleAccountsId> | null = null;

/** Loads Google's script once. */
export function loadGoogle(): Promise<GoogleAccountsId> {
  const ready = window.google?.accounts?.id;
  if (ready) {
    return Promise.resolve(ready);
  }
  loading ??= new Promise<GoogleAccountsId>((resolve, reject) => {
    const script = document.createElement('script');
    script.src = GOOGLE_SCRIPT;
    script.async = true;
    script.onload = () => {
      const id = window.google?.accounts?.id;
      if (id) {
        resolve(id);
      } else {
        reject(new Error('Google did not load'));
      }
    };
    script.onerror = () => reject(new Error('Google did not load'));
    document.head.appendChild(script);
  }).catch((error: unknown) => {
    // A later attempt may work, after a network error.
    loading = null;
    throw error;
  });
  return loading;
}
