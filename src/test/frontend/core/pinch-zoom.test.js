const { loadFrontend } = require('../helpers/load');

function wheel(win, init) {
  return new win.WheelEvent('wheel', { deltaY: -12, bubbles: true, cancelable: true, ...init });
}

describe('pinch zoom', () => {
  it('cancels a trackpad pinch, which reaches the page as a ctrl+wheel', () => {
    const win = loadFrontend([]);
    const pinch = wheel(win, { ctrlKey: true });
    win.document.getElementById('conversation').dispatchEvent(pinch);
    expect(pinch.defaultPrevented).toBe(true);
  });

  it('leaves a plain scroll to the page', () => {
    const win = loadFrontend([]);
    const scroll = wheel(win, {});
    win.document.getElementById('conversation').dispatchEvent(scroll);
    expect(scroll.defaultPrevented).toBe(false);
  });

  it('cancels the gesture events a pinch can also raise', () => {
    const win = loadFrontend([]);
    for (const name of ['gesturestart', 'gesturechange', 'gestureend']) {
      const gesture = new win.Event(name, { bubbles: true, cancelable: true });
      win.document.body.dispatchEvent(gesture);
      expect(gesture.defaultPrevented).toBe(true);
    }
  });
});
