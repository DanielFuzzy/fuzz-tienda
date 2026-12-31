import { landing } from './login-page';

describe('where signing in leads', () => {
  it('takes an admin back to the page that asked, or home', () => {
    expect(landing(true, '/collection')).toBe('/collection');
    expect(landing(true, undefined)).toBe('/storage');
  });

  it('never takes a client into the private area', () => {
    expect(landing(false, '/collection')).toBe('/catalogo');
    expect(landing(false, '/catalogo/a1')).toBe('/catalogo/a1');
    expect(landing(false, '/cuenta')).toBe('/cuenta');
    expect(landing(false, undefined)).toBe('/catalogo');
  });

  it('stays on this site', () => {
    expect(landing(true, '//evil.example')).toBe('/storage');
    expect(landing(true, 'https://evil.example')).toBe('/storage');
  });
});
