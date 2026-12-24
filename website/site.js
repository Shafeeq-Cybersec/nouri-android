const $ = (selector, root = document) => root.querySelector(selector);
const all = (selector, root = document) => [...root.querySelectorAll(selector)];

const menu = $('.menu');
const nav = $('#navigation');
function setMenu(open) {
  menu.setAttribute('aria-expanded', String(open));
  nav.classList.toggle('open', open);
}
menu.addEventListener('click', () => {
  const open = !nav.classList.contains('open');
  setMenu(open);
  if (open) $('a', nav).focus({ preventScroll: true });
});
document.addEventListener('click', event => {
  if (!menu.contains(event.target)) setMenu(false);
});
document.addEventListener('keydown', event => {
  if (event.key === 'Escape' && nav.classList.contains('open')) {
    setMenu(false);
    menu.focus();
  }
});
nav.addEventListener('focusout', event => {
  if (!nav.contains(event.relatedTarget) && event.relatedTarget !== menu) setMenu(false);
});

const sections = all('a[href^="#"]', nav).map(link => ({
  link, section: $(link.hash)
}));
const bar = $('.topbar');
function highlightSection() {
  bar.classList.toggle('scrolled', window.scrollY > 16);
  const threshold = bar.offsetHeight + 80;
  const atEnd = window.scrollY + window.innerHeight >= document.documentElement.scrollHeight - 2;
  const current = atEnd ? sections.at(-1) :
    sections.findLast(item => item.section.getBoundingClientRect().top <= threshold);
  for (const item of sections) {
    if (item === current) item.link.setAttribute('aria-current', 'location');
    else item.link.removeAttribute('aria-current');
  }
}
window.addEventListener('scroll', highlightSection, { passive: true });
window.addEventListener('resize', highlightSection);
highlightSection();

// Give the mockups a small depth shift while a mouse moves across them.
const devices = $('.devices');
const canTilt = matchMedia('(hover: hover) and (prefers-reduced-motion: no-preference)');
devices.addEventListener('pointermove', event => {
  if (!canTilt.matches || event.pointerType !== 'mouse') return;
  const rect = devices.getBoundingClientRect();
  devices.style.setProperty('--tilt-x', (0.5 - (event.clientY - rect.top) / rect.height) * 7 + 'deg');
  devices.style.setProperty('--tilt-y', ((event.clientX - rect.left) / rect.width - 0.5) * 10 + 'deg');
});
devices.addEventListener('pointerleave', () => {
  devices.style.removeProperty('--tilt-x');
  devices.style.removeProperty('--tilt-y');
});

// The scroll strip also works with native touch gestures and trackpads.
const strip = $('#screens');
const indicator = $('.gallery-track span');
const screens = all('.screen', strip);
const previous = $('.gallery .previous');
const next = $('.gallery .next');
function updateControls() {
  previous.disabled = strip.scrollLeft <= 1;
  next.disabled = strip.scrollLeft + strip.clientWidth >= strip.scrollWidth - 1;
  indicator.style.width = 100 * strip.clientWidth / strip.scrollWidth + '%';
  indicator.style.transform = 'translateX(' + 100 * strip.scrollLeft / strip.clientWidth + '%)';
}
function scrollByScreen(direction) {
  const width = screens[1].offsetLeft - screens[0].offsetLeft;
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  strip.scrollBy({ left: direction * width, behavior: reduced ? 'instant' : 'smooth' });
}
previous.onclick = () => scrollByScreen(-1);
next.onclick = () => scrollByScreen(1);
strip.addEventListener('scroll', updateControls, { passive: true });
new ResizeObserver(updateControls).observe(strip);
updateControls();

for (const dialog of all('dialog')) {
  $('.close', dialog).onclick = () => dialog.close();
  dialog.addEventListener('click', event => {
    if (event.target !== dialog) return;
    const r = dialog.getBoundingClientRect();
    if (event.clientX < r.left || event.clientX > r.right ||
        event.clientY < r.top || event.clientY > r.bottom) dialog.close();
  });
}

const viewer = $('.viewer');
const photo = $('img', viewer);
let activeScreen = 0;
function showScreen(index) {
  activeScreen = (index + screens.length) % screens.length;
  const screen = screens[activeScreen];
  photo.src = screen.href;
  photo.alt = $('img', screen).alt;
  $('#caption').textContent = $('h3', screen).textContent + ' · ' + (activeScreen + 1) + ' / ' + screens.length;
}
for (const link of all('.phone, .screen')) {
  link.addEventListener('click', event => {
    if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    showScreen(screens.findIndex(screen => screen.href === link.href));
    viewer.showModal();
  });
}
$('.previous', viewer).onclick = () => showScreen(activeScreen - 1);
$('.next', viewer).onclick = () => showScreen(activeScreen + 1);
viewer.addEventListener('keydown', event => {
  if (event.key === 'ArrowLeft') showScreen(activeScreen - 1);
  if (event.key === 'ArrowRight') showScreen(activeScreen + 1);
});
let touchStart;
photo.addEventListener('touchstart', event => {
  touchStart = event.touches.length === 1 ? event.touches[0].clientX : null;
}, { passive: true });
photo.addEventListener('touchend', event => {
  if (touchStart === null) return;
  const distance = event.changedTouches[0].clientX - touchStart;
  if (Math.abs(distance) > 48) showScreen(activeScreen - Math.sign(distance));
  touchStart = null;
});

// Keep the last image visible while its replacement loads on slower connections.
const widgetChoices = all('[data-widget]');
const stage = $('#widget-preview');
const widgetImage = $('img', stage);
const widgetDescription = $('p', stage);
widgetChoices[0].dataset.description = widgetDescription.textContent;
const balanceAlt = widgetImage.alt;
let requestedWidget = widgetChoices[0];
for (const choice of widgetChoices) {
  choice.addEventListener('click', async () => {
    requestedWidget = choice;
    if (choice.getAttribute('aria-pressed') === 'true') return;
    const image = new Image();
    image.src = 'assets/widgets/' + choice.dataset.widget + '.png';
    try { await image.decode(); } catch { return; }
    if (requestedWidget !== choice) return;
    widgetChoices.forEach(item => item.setAttribute('aria-pressed', String(item === choice)));
    const title = choice.textContent.trim();
    widgetImage.src = image.src;
    widgetImage.alt = choice === widgetChoices[0] ? balanceAlt : title + ' widget with sample data';
    $('h3', stage).textContent = title;
    widgetDescription.textContent = choice.dataset.description;
    if (matchMedia('(prefers-reduced-motion: no-preference)').matches && widgetImage.animate) {
      widgetImage.animate([{ opacity: .4, transform: 'translateY(6px) scale(.98)' },
        { opacity: 1, transform: 'none' }], { duration: 260, easing: 'ease-out' });
    }
  });
}

// Share the public release even from a local copy of the page.
const apk = $('#apk');
const downloadURL = apk.href;
const scan = $('.scan-dialog');
// The offline distribution ZIP also contains a local copy of the same APK.
if (location.protocol === 'file:') {
  const filename = new URL(downloadURL).pathname.split('/').pop();
  for (const link of all('a[download]')) link.href = 'downloads/' + filename;
}
try {
  const qr = qrcode(0, 'M');
  qr.addData(downloadURL);
  qr.make();
  const svg = qr.createSvgTag({ cellSize: 6, scalable: true });
  for (const target of all('.qr-image')) {
    target.innerHTML = svg;
    $('svg', target).setAttribute('aria-hidden', 'true');
    $('path', target).setAttribute('fill', '#062a53');
  }
} catch {
  for (const image of all('.qr-image')) image.hidden = true;
  for (const hint of all('.scan-hint')) hint.textContent = 'The code is unavailable. Use the APK link to download Nouri.';
}
for (const button of all('[data-scan]')) button.onclick = () => scan.showModal();
$('a', scan).onclick = () => scan.close();
scan.addEventListener('close', () => { $('.copy-status', scan).textContent = ''; });

for (const button of all('[data-copy]')) {
  button.addEventListener('click', async () => {
    const checksum = button.dataset.copy === 'checksum';
    const value = checksum ? $('.checksum code').textContent : downloadURL;
    const status = $('.copy-status', button.closest('dialog, details'));
    try {
      await navigator.clipboard.writeText(value);
      status.textContent = checksum ? 'Checksum copied.' : 'Download link copied.';
    } catch {
      status.textContent = checksum ? 'Select the checksum above to copy it.' : value;
    }
  });
}
