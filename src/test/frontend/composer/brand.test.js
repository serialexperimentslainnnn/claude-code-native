const { loadFrontend } = require('../helpers/load');

function mount(agent) {
  const win = loadFrontend(['app-composer.js', 'app-transcript.js']);
  win.CC.send = () => {};
  win.CC.composer.send = () => {};
  win.cc.state({ agent, turnActive: false, running: true, guardOn: true, queue: [] });
  return win;
}

const input = (win) => win.document.querySelector('.composer-input');
const names = (win) =>
  Array.from(win.document.querySelectorAll('.msg.assistant .name')).map((n) => n.textContent);

describe('the chat is branded after the agent that answers', () => {
  it('asks Lumo while Lumo is the agent, and Claude again once it is not', () => {
    const win = mount('lumo');
    expect(input(win).placeholder).toBe('Ask Lumo, or type / for commands');
    expect(input(win).getAttribute('aria-label')).toBe('Message Lumo');
    expect(win.document.querySelector('#empty .empty-title').textContent).toBe('Lumo Code');
    expect(win.document.body.getAttribute('data-agent')).toBe('lumo');
    expect(win.document.querySelector('#empty .empty-mark svg')).not.toBeNull();

    win.cc.state({ agent: 'claude', running: true, queue: [] });
    expect(input(win).placeholder).toBe('Ask Claude, or type / for commands');
    expect(win.document.querySelector('#empty .empty-sub').textContent).toBe(
      'Ask Claude, or type / for commands.'
    );
    expect(win.document.querySelector('#empty .empty-mark').textContent).toBe('✶');
  });

  it('signs assistant rows with the agent, rows already drawn included', () => {
    const win = mount('lumo');
    win.cc.clear();
    win.cc.batch([{ id: 1, speaker: 'ASSISTANT', text: 'hello', state: 'FINISHED' }]);
    expect(names(win)).toEqual(['Lumo']);
    expect(win.document.querySelector('.msg.assistant .avatar-star svg')).not.toBeNull();

    win.cc.state({ agent: 'claude', running: true, queue: [] });
    expect(names(win)).toEqual(['Claude']);
    expect(win.document.querySelector('.msg.assistant .avatar-star').textContent).toBe('✶');
    win.cc.batch([{ id: 2, speaker: 'ASSISTANT', text: 'again', state: 'FINISHED' }]);
    expect(names(win)).toEqual(['Claude', 'Claude']);
  });

  it('is Claude when the host names no agent', () => {
    const win = loadFrontend(['app-composer.js']);
    win.CC.send = () => {};
    win.CC.composer.send = () => {};
    win.cc.state({ running: true, queue: [] });
    expect(input(win).getAttribute('aria-label')).toBe('Message Claude');
  });
});
