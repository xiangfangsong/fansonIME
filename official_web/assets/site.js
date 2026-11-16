/* Navigation only. No requests, cookies, storage or analytics. Apache-2.0. */
(() => {
  const button = document.querySelector('.menu-toggle');
  const nav = document.querySelector('#site-nav');
  if (!button || !nav) return;
  document.documentElement.classList.add('js');
  button.hidden = false;
  const setOpen = (open) => {
    nav.dataset.open = String(open);
    button.setAttribute('aria-expanded', String(open));
    button.textContent = open ? '收起菜单 −' : '菜单 +';
  };
  setOpen(false);
  button.addEventListener('click', () => setOpen(nav.dataset.open !== 'true'));
  nav.addEventListener('click', (event) => {
    if (event.target.closest('a')) setOpen(false);
  });
  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape' && nav.dataset.open === 'true') {
      setOpen(false);
      button.focus();
    }
  });
  document.addEventListener('click', (event) => {
    if (!event.target.closest('.site-header')) setOpen(false);
  });
})();
