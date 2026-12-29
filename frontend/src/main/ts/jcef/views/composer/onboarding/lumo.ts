(function () {
  'use strict';

  const cc = (window.cc = window.cc || {});
  const CC = (window.CC = window.CC || ({} as CcShared));
  const CX = (CC.composer = CC.composer || ({} as ComposerNs));

  let methods: readonly InstallMethod[] = [];
  let buttons: HTMLButtonElement[] = [];
  let built = false;
  let wired = false;
  let announcedMissing = false;
  let announcedAuth = false;

  function byId<T extends HTMLElement>(id: string): T | null {
    return document.getElementById(id) as T | null;
  }

  function setText(id: string, text: string): void {
    const el = byId(id);
    if (el) el.textContent = text;
  }

  function announce(text: string): void {
    if (CC.announce) CC.announce(text);
  }

  let authUrl = '';

  function setUrl(url: string): void {
    authUrl = url;
    ['lumo-url-open', 'lumo-url-copy'].forEach(function (id) {
      const b = byId<HTMLButtonElement>(id);
      if (b) b.disabled = !url;
    });
  }

  function step(name: string, message?: string, url?: string): void {
    const card = byId('lumo-auth-card');
    if (!card) return;
    const requested = name;
    if (name === 'url' || name === 'code') name = 'waiting';
    const steps = card.querySelectorAll<HTMLElement>('.lumo-step');
    for (let i = 0; i < steps.length; i++) {
      steps[i].hidden = steps[i].getAttribute('data-step') !== name;
    }
    if (name === 'idle') setUrl('');
    if (requested === 'url' && url) setUrl(url);
    if (requested === 'code') {
      setText('lumo-code-label', 'Paste the code from the browser (or just finish there)');
      const c = byId('lumo-code');
      if (c) c.focus();
    }
    if (name === 'error') setText('lumo-auth-error', message || 'Sign-in failed. Please try again.');
  }

  function resetButtons(): void {
    buttons.forEach(function (b, i) {
      b.textContent = (methods[i] && methods[i].label) || '';
      b.classList.remove('installing');
      b.setAttribute('aria-busy', 'false');
    });
  }

  function installRow(m: InstallMethod): HTMLElement {
    const row = document.createElement('div');
    row.className = 'boot-install';
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'btn primary boot-install-btn';
    btn.textContent = m.label || '';
    btn.addEventListener('click', function () {
      setText('lumo-path-err', '');
      btn.textContent = 'Installing…';
      btn.classList.add('installing');
      btn.setAttribute('aria-busy', 'true');
      announce('Installing Lumo Code. Watch the IDE terminal for progress.');
      CC.send({ type: 'lumoInstall', method: m.id });
    });
    buttons.push(btn);
    row.appendChild(btn);
    const hint = document.createElement('div');
    hint.className = 'boot-install-hint';
    const label = document.createElement('span');
    label.className = 'boot-install-hint-label';
    label.textContent = 'or copy this command to ' + (m.shell || 'a shell') + ':';
    const code = document.createElement('code');
    code.className = 'boot-install-cmd';
    code.textContent = m.display;
    const copy = document.createElement('button');
    copy.type = 'button';
    copy.className = 'btn ghost boot-install-copy';
    copy.textContent = 'Copy';
    copy.setAttribute('aria-label', 'Copy the Lumo Code install command');
    copy.addEventListener('click', function () {
      CC.send({ type: 'copy', text: m.display });
      if (CC.flashCopied) CC.flashCopied(copy);
    });
    hint.appendChild(label);
    hint.appendChild(code);
    hint.appendChild(copy);
    row.appendChild(hint);
    return row;
  }

  function renderInstalls(): void {
    const box = byId('lumo-installs');
    if (!box || built) return;
    box.textContent = '';
    buttons = [];
    methods.forEach(function (m) {
      box.appendChild(installRow(m));
    });
    built = true;
  }

  function on(id: string, fn: (e: MouseEvent) => void): void {
    const el = byId(id);
    if (el) el.addEventListener('click', fn);
  }

  function onEnter(input: HTMLInputElement | null, fn: () => void): void {
    if (!input) return;
    input.addEventListener('keydown', function (e: KeyboardEvent) {
      if (e.key === 'Enter' && !e.isComposing) fn();
    });
  }

  function wire(): void {
    if (wired) return;
    wired = true;
    on('lumo-recheck', function () {
      setText('lumo-path-err', '');
      CC.send({ type: 'recheckBinary' });
    });
    const path = byId<HTMLInputElement>('lumo-path');
    const usePath = function () {
      setText('lumo-path-err', '');
      CC.send({ type: 'lumoSetPath', path: path ? path.value : '' });
    };
    on('lumo-path-use', usePath);
    onEnter(path, usePath);
    on('lumo-auth-proton', function () {
      step('waiting');
      CC.send({ type: 'lumoLogin' });
    });
    on('lumo-key-toggle', function (e) {
      const fields = byId('lumo-key-fields');
      if (!fields) return;
      const open = fields.hidden;
      fields.hidden = !open;
      const btn = e.currentTarget as HTMLElement;
      btn.setAttribute('aria-expanded', open ? 'true' : 'false');
      btn.textContent = open ? 'Hide the API key field' : 'Use a Lumo API key instead';
    });
    const key = byId<HTMLInputElement>('lumo-key');
    const useKey = function () {
      const value = key ? key.value : '';
      if (key) key.value = '';
      CC.send({ type: 'lumoUseKey', key: value });
    };
    on('lumo-key-use', useKey);
    onEnter(key, useKey);
    on('lumo-url-open', function () {
      if (authUrl) CC.send({ type: 'open', url: authUrl });
    });
    on('lumo-url-copy', function (e) {
      CC.send({ type: 'copy', text: authUrl });
      if (CC.flashCopied) CC.flashCopied(e.currentTarget as HTMLElement);
    });
    const code = byId<HTMLInputElement>('lumo-code');
    const useCode = function () {
      const value = code ? code.value : '';
      if (code) code.value = '';
      if (value.trim()) CC.send({ type: 'submitLoginCode', code: value });
    };
    on('lumo-code-use', useCode);
    onEnter(code, useCode);
    on('lumo-auth-cancel', function () {
      CC.send({ type: 'cancelLogin' });
      step('idle');
    });
    on('lumo-auth-retry', function () {
      step('idle');
    });
    on('lumo-auth-dismiss', function () {
      CC.send({ type: 'dismissAuth' });
    });
  }

  CX.renderLumo = function (s: ComposerState): void {
    const lumo = s.agent === 'lumo';
    const missing = lumo && !!s.binaryMissing;
    const box = byId('lumo-missing');
    if (box) box.hidden = !missing;
    if (missing) {
      wire();
      renderInstalls();
      if (!announcedMissing) announce('Lumo Code was not found. Install options are available.');
    }
    announcedMissing = missing;
    const card = byId('lumo-auth-card');
    if (!card) return;
    const wanted = lumo && CX.authWanted(s);
    if (wanted && card.hidden) {
      wire();
      step('idle');
      if (!announcedAuth) announce('Sign in to Lumo Code. Options are available.');
    }
    announcedAuth = wanted;
    card.hidden = !wanted;
  };

  CX.setLumoInstallMethods = function (list: InstallMethod[]): void {
    methods = list;
    built = false;
    renderInstalls();
  };

  cc.lumoAuthState = function (s?: unknown): void {
    const st = s as { step?: unknown; message?: unknown; url?: unknown } | null;
    if (!st || !st.step) return;
    const url = st.url == null ? undefined : String(st.url);
    step(String(st.step), st.message == null ? undefined : String(st.message), url);
  };

  cc.lumoBootError = function (msg?: unknown): void {
    resetButtons();
    setText('lumo-path-err', String(msg == null ? '' : msg));
  };
})();
