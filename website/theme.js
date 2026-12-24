// Apply the last explicit choice before the first paint, including on the policy page.
(() => {
  const root = document.documentElement;
  const key = 'nouri-appearance';
  const read = () => {
    try { return localStorage.getItem(key); } catch { return null; }
  };
  root.dataset.theme = read() === 'night' ? 'night' : 'day';

  document.addEventListener('DOMContentLoaded', () => {
    const toggle = document.querySelector('.theme');
    const dashboard = document.querySelector('.front');

    function render(theme) {
      const night = theme === 'night';
      root.dataset.theme = theme;
      const label = night ? 'Switch to day mode' : 'Switch to night mode';
      toggle.setAttribute('aria-label', label);
      toggle.title = label;
      document.querySelector('meta[name="theme-color"]').content = night ? '#041327' : '#e5f5ff';
      if (dashboard) {
        const image = night ? 'today' : 'daylight';
        dashboard.href = 'assets/screens/' + image + '.webp';
        dashboard.querySelector('img').src = dashboard.href;
      }
    }

    render(root.dataset.theme);
    toggle.addEventListener('click', () => {
      const theme = root.dataset.theme === 'day' ? 'night' : 'day';
      try { localStorage.setItem(key, theme); } catch { /* Private storage is optional. */ }
      if (document.startViewTransition && matchMedia('(prefers-reduced-motion: no-preference)').matches) {
        // Chrome can skip the animation when a phone rotates mid-transition.
        // The update callback still applies the theme in that case.
        const transition = document.startViewTransition(() => render(theme));
        transition.ready.catch(error => {
          if (!['AbortError', 'InvalidStateError'].includes(error.name)) console.error(error);
        });
      } else {
        render(theme);
      }
    });
    window.addEventListener('pageshow', () => {
      const saved = read();
      if (saved && saved !== root.dataset.theme) render(saved);
    });
  });
})();
