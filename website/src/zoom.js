/* Click a screenshot to see it at full size; click again or press Escape to close. */
if (typeof document !== 'undefined') {
  let overlay = null;
  const close = () => {
    if (overlay) {
      overlay.remove();
      overlay = null;
    }
  };
  document.addEventListener('click', (event) => {
    if (overlay) {
      close();
      return;
    }
    const image = event.target.closest && event.target.closest('.theme-doc-markdown img');
    if (!image || image.closest('a')) {
      return;
    }
    overlay = document.createElement('div');
    overlay.className = 'zoom-overlay';
    overlay.setAttribute('role', 'dialog');
    overlay.setAttribute('aria-label', image.alt || 'Screenshot');
    const large = document.createElement('img');
    large.src = image.currentSrc || image.src;
    large.alt = image.alt;
    overlay.appendChild(large);
    document.body.appendChild(overlay);
  });
  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') {
      close();
    }
  });
}
