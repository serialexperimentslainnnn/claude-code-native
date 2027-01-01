(function () {
  'use strict';

  const CC = (window.CC = window.CC || ({} as CcShared));
  const CX = (CC.composer = CC.composer || ({} as ComposerNs));

  let rcOn = false;
  let rcError: string | null = null;
  let rcOffered = true;
  let rcBtnRef: HTMLElement | null = null;

  function phoneGlyph(): string {
    return (
      '<svg viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.4" ' +
      'stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' +
      '<rect x="4.6" y="1.5" width="6.8" height="13" rx="1.6"/><path d="M7 12.4h2"/></svg>'
    );
  }

  function applyRemoteControl(): void {
    if (!rcBtnRef) return;
    rcBtnRef.classList.toggle('active', rcOn);
    rcBtnRef.setAttribute('aria-pressed', rcOn ? 'true' : 'false');
    rcBtnRef.classList.toggle('failed', !rcOn && !!rcError);
    if (!rcOn && rcError) rcBtnRef.title = rcError;
    else if (rcOn) rcBtnRef.title = 'Remote Control is on — click to disconnect this chat from claude.ai';
    else rcBtnRef.title = 'Remote Control is off — click to drive this chat from claude.ai';
  }

  CX.setRemoteControlOffered = function (offered: boolean): void {
    rcOffered = offered;
    if (rcBtnRef) rcBtnRef.hidden = !offered;
  };

  CX.setRemoteControlOn = function (on: boolean | undefined, error: unknown): void {
    const next = on === true;
    const nextError = typeof error === 'string' && error ? error : null;
    if (next === rcOn && nextError === rcError) return;
    rcOn = next;
    rcError = nextError;
    applyRemoteControl();
  };

  CX.buildRemoteControlButton = function (): HTMLElement {
    const rcBtn = CX.h('button', {
      class: 'bar-icon',
      attrs: { type: 'button', 'aria-label': 'Remote Control' },
      on: {
        click: function (e: Event) {
          e.preventDefault();
          e.stopPropagation();
          CX.send({ type: 'settingsToggle', key: 'remoteControl', on: !rcOn });
        },
      },
    });
    rcBtn.innerHTML = phoneGlyph();
    rcBtnRef = rcBtn;
    rcBtn.hidden = !rcOffered;
    applyRemoteControl();
    return rcBtn;
  };
})();
