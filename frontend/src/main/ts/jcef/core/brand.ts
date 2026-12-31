(function () {
  'use strict';

  const CC = (window.CC = window.CC || ({} as CcShared));

  const LUMO_CAT =
    '<svg viewBox="0 0 32 32" aria-hidden="true">' +
    '<rect x="1" y="1" width="30" height="30" rx="8" fill="#EFEAFF"/>' +
    '<path d="M7 11q0-6 3-6l3.5 4.5h5L22 5q3 0 3 6v6q0 7.5-9 7.5T7 17z" fill="#6D4AFF"/>' +
    '<path d="M9.3 7.4l2.4 3.1H9.3zM22.7 7.4l-2.4 3.1h2.4z" fill="#F7A8D8"/>' +
    '<ellipse cx="12.3" cy="15.4" rx="2.7" ry="3" fill="#fff"/><ellipse cx="19.7" cy="15.4" rx="2.7" ry="3" fill="#fff"/>' +
    '<ellipse cx="12.6" cy="15.8" rx="1.4" ry="2.1" fill="#2A1C6B"/><ellipse cx="20" cy="15.8" rx="1.4" ry="2.1" fill="#2A1C6B"/>' +
    '<circle cx="13.2" cy="14.6" r=".55" fill="#fff"/><circle cx="20.6" cy="14.6" r=".55" fill="#fff"/>' +
    '<path d="M15 19.3h2l-1 1.3z" fill="#F7A8D8"/>' +
    '<path d="M14 20.8q2 1.4 4 0" fill="none" stroke="#2A1C6B" stroke-width=".7" stroke-linecap="round"/>' +
    '<path d="M10 24.6h12" stroke="#F7B733" stroke-width="1.6" stroke-linecap="round"/>' +
    '<circle cx="16" cy="25.7" r="1.5" fill="#FFC73A"/>' +
    '</svg>';

  const BRANDS: Record<string, AgentBrand> = {
    claude: { name: 'Claude', product: 'Claude Code', mark: '✶' },
    lumo: { name: 'Lumo', product: 'Lumo Code', mark: LUMO_CAT },
  };

  let agent = 'claude';

  function setText(selector: string, text: string): void {
    const nodes = document.querySelectorAll<HTMLElement>(selector);
    for (let i = 0; i < nodes.length; i++) nodes[i].textContent = text;
  }

  function setHtml(selector: string, html: string): void {
    const nodes = document.querySelectorAll<HTMLElement>(selector);
    for (let i = 0; i < nodes.length; i++) nodes[i].innerHTML = html;
  }

  function brandInput(input: HTMLTextAreaElement): void {
    const brand = BRANDS[agent];
    input.placeholder = 'Ask ' + brand.name + ', or type / for commands';
    input.setAttribute('aria-label', 'Message ' + brand.name);
  }

  function apply(): void {
    const brand = BRANDS[agent];
    document.body.setAttribute('data-agent', agent);
    setText('#empty .empty-title', brand.product);
    setText('#empty .empty-sub', 'Ask ' + brand.name + ', or type / for commands.');
    setHtml('#empty .empty-mark', brand.mark);
    setText('.msg.assistant .msg-head .name', brand.name);
    setHtml('.msg.assistant .avatar-star', brand.mark);
    const input = document.querySelector<HTMLTextAreaElement>('.composer-input');
    if (input) brandInput(input);
  }

  CC.brand = function (of?: string): AgentBrand {
    return (of && BRANDS[of]) || BRANDS[agent];
  };

  CC.brandInput = brandInput;

  CC.setAgent = function (next: unknown): void {
    const wanted = next === 'lumo' ? 'lumo' : 'claude';
    if (wanted === agent && document.body.getAttribute('data-agent')) return;
    agent = wanted;
    apply();
  };
})();
