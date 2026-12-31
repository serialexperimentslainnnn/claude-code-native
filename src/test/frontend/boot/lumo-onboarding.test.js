const { loadFrontend } = require('../helpers/load');

describe('lumo onboarding screens', () => {
  let win, sent;
  beforeEach(() => {
    win = loadFrontend(['app-composer.js'], { vendor: false });
    sent = [];
    win.CC.send = (m) => sent.push(m);
    win.cc.meta({
      installMethods: [
        { id: 'sh', label: 'Install via the official script', display: 'claude', shell: 'bash' },
      ],
      lumoInstallMethods: [
        {
          id: 'lumo-sh',
          label: 'Install Lumo Code via the official script',
          display: 'curl -fsSL https://lumo.protondownload.com/code/latest/install.sh | sh',
          shell: 'sh',
        },
      ],
    });
  });

  const el = (id) => win.document.getElementById(id);

  it('shows the lumo install card, not the claude one, when lumo is missing', () => {
    win.cc.state({ agent: 'lumo', starting: false, running: false, binaryMissing: true });
    expect(el('boot').hidden).toBe(false);
    expect(el('lumo-missing').hidden).toBe(false);
    expect(el('boot-missing').hidden).toBe(true);
    expect(el('boot-name').textContent).toBe('Loading Lumo Code');
  });

  it('keeps the claude install card for claude', () => {
    win.cc.state({ agent: 'claude', starting: false, running: false, binaryMissing: true });
    expect(el('boot-missing').hidden).toBe(false);
    expect(el('lumo-missing').hidden).toBe(true);
  });

  it('runs the chosen lumo installer and shows its exact command', () => {
    win.cc.state({ agent: 'lumo', starting: false, running: false, binaryMissing: true });
    expect(el('lumo-installs').textContent).toContain('lumo.protondownload.com/code/latest/install.sh');
    el('lumo-installs').querySelector('.boot-install-btn').click();
    expect(sent).toContainEqual({ type: 'lumoInstall', method: 'lumo-sh' });
  });

  it('sends a typed path and shows the refusal it gets back', () => {
    win.cc.state({ agent: 'lumo', starting: false, running: false, binaryMissing: true });
    el('lumo-path').value = '/opt/lumo';
    el('lumo-path-use').click();
    expect(sent).toContainEqual({ type: 'lumoSetPath', path: '/opt/lumo' });
    win.cc.lumoBootError('That file does not exist.');
    expect(el('lumo-path-err').textContent).toBe('That file does not exist.');
  });

  it('raises the lumo sign-in card instead of the claude one', () => {
    win.cc.state({ agent: 'lumo', starting: false, running: false, needsLogin: true });
    expect(el('lumo-auth-card').hidden).toBe(false);
    expect(el('auth-card').hidden).toBe(true);
    expect(el('boot').hidden).toBe(true);
  });

  it('signs in with proton and follows the host through the steps', () => {
    win.cc.state({ agent: 'lumo', starting: false, running: false, needsLogin: true });
    el('lumo-auth-proton').click();
    expect(sent).toContainEqual({ type: 'lumoLogin' });
    const visible = () =>
      Array.from(el('lumo-auth-card').querySelectorAll('.lumo-step'))
        .filter((s) => !s.hidden)
        .map((s) => s.dataset.step);
    expect(visible()).toEqual(['waiting']);
    win.cc.lumoAuthState({ step: 'error', message: 'No Proton sign-in arrived.' });
    expect(visible()).toEqual(['error']);
    expect(el('lumo-auth-error').textContent).toBe('No Proton sign-in arrived.');
  });

  it('opens the sign-in link by itself and keeps it at hand', () => {
    win.cc.state({ agent: 'lumo', starting: false, running: false, needsLogin: true });
    el('lumo-auth-proton').click();
    expect(el('lumo-url-open').disabled).toBe(true);
    win.cc.lumoAuthState({ step: 'url', url: 'https://account.proton.me/lumo/auth?x=1' });
    const opened = () =>
      sent.filter((m) => m.type === 'open' && m.url === 'https://account.proton.me/lumo/auth?x=1').length;
    expect(opened()).toBe(1);
    expect(el('lumo-url-open').disabled).toBe(false);
    el('lumo-url-open').click();
    expect(opened()).toBe(2);
    expect(el('lumo-code')).toBeNull();
  });

  it('says when the session is going into the password safe and drops the spent link', () => {
    win.cc.state({ agent: 'lumo', starting: false, running: false, needsLogin: true });
    win.cc.lumoAuthState({ step: 'url', url: 'https://account.proton.me/lumo/auth?x=1' });
    win.cc.lumoAuthState({ step: 'saving' });
    const saving = el('lumo-auth-card').querySelector('[data-step="saving"]');
    expect(saving.hidden).toBe(false);
    expect(saving.textContent).toContain('password safe');
    expect(el('lumo-url-open').disabled).toBe(true);
  });

  it('hands an api key over and clears the field', () => {
    win.cc.state({ agent: 'lumo', starting: false, running: false, needsLogin: true });
    el('lumo-key-toggle').click();
    el('lumo-key').value = 'lk-123';
    el('lumo-key-use').click();
    expect(sent).toContainEqual({ type: 'lumoUseKey', key: 'lk-123' });
    expect(el('lumo-key').value).toBe('');
  });

  it('hides the remote control button on lumo and brings it back on claude', () => {
    const rc = () => win.document.querySelector('button[aria-label="Remote Control"]');
    win.cc.state({ agent: 'lumo', starting: false, running: true });
    expect(rc().hidden).toBe(true);
    win.cc.state({ agent: 'claude', starting: false, running: true });
    expect(rc().hidden).toBe(false);
  });

  it('hides both lumo screens once the session runs', () => {
    win.cc.state({ agent: 'lumo', starting: false, running: true });
    expect(el('lumo-auth-card').hidden).toBe(true);
    expect(el('lumo-missing').hidden).toBe(true);
  });
});
