// Android WebView forwards directional keys to the focused document.
document.addEventListener('keydown', event => {
  if (event.defaultPrevented || event.altKey || event.ctrlKey || event.metaKey) return;
  const step = {ArrowDown: 1, ArrowRight: 1, ArrowUp: -1, ArrowLeft: -1}[event.key];
  if (!step) return;
  const active = document.activeElement;
  if (active.matches('textarea,select') || (active.matches('input') && /Left|Right/.test(event.key))) return;
  const controls = [...document.querySelectorAll('input,textarea,button,select,summary')]
    .filter(item => !item.disabled && item.getClientRects().length);
  if (!controls.length) return;
  const current = controls.indexOf(active);
  const index = current < 0 ? (step > 0 ? 0 : controls.length - 1) : (current + step + controls.length) % controls.length;
  event.preventDefault();
  controls[index].focus();
  controls[index].scrollIntoView({block:'nearest'});
});
