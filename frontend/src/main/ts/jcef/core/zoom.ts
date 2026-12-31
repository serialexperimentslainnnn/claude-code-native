(function () {
  'use strict';

  const GESTURES = ['gesturestart', 'gesturechange', 'gestureend'];

  function cancel(ev: Event): void {
    if (ev.cancelable) ev.preventDefault();
  }

  window.addEventListener(
    'wheel',
    function (ev: WheelEvent) {
      if (ev.ctrlKey) cancel(ev);
    },
    { passive: false }
  );

  GESTURES.forEach(function (name) {
    window.addEventListener(name, cancel, { passive: false });
  });
})();
