// Verify the exact bytes handed to the browser. No network redirect or second APK request.
(() => {
  const dialog = document.querySelector('.download-dialog');
  const find = selector => dialog.querySelector(selector);
  const expected = document.querySelector('.checksum code');
  const version = expected.dataset.version;
  const size = Number(expected.dataset.bytes);
  const checksum = expected.textContent.trim().toLowerCase();
  const local = location.protocol === 'file:';
  const megabytes = bytes => (bytes / 1e6).toFixed(1);
  const total = megabytes(size) + ' MB';
  const action = find('.file-action');
  const secondary = find('.file-secondary');
  const save = find('.file-save');
  const progress = find('.file-progress');
  const input = find('input');
  const summary = find('.file-summary');
  const notice = find('.file-report');
  const live = location.origin === 'https://shafeeq-cybersec.github.io' &&
    /^\/nouri-app\/(?:index\.html)?$/.test(location.pathname);
  let reporting;
  let noticeRevision = 0;
  let active;
  let blobURL;
  let returnFocus;

  class Mismatch extends Error {}

  // Report only a completed live transfer with a different digest. Never upload
  // file data or notify for local selections, cancellations or transport errors.
  async function sendAlert() {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 15000);
    try {
      const response = await fetch('https://nouri-integrity-shafeeq.netlify.app/mismatch', {
        method: 'POST', body: 'sha256:' + version, credentials: 'omit',
        redirect: 'error', referrerPolicy: 'no-referrer', keepalive: true,
        signal: controller.signal
      });
      if (response.status === 200) {
        const { status } = await response.json();
        if (status === 'accepted' || status === 'duplicate') return status;
      }
    } catch {
      // A report is best effort. The integrity decision never depends on it.
    } finally {
      clearTimeout(timer);
    }
    return 'unconfirmed';
  }

  function reportState(status) {
    const [title, detail] = {
      sending: ['Alerting the developer…', 'Only the version and issue are sent.'],
      accepted: ['Report sent to developer', 'Your APK stayed on this device.'],
      duplicate: ['Already reported', 'The developer has a recent report.'],
      unconfirmed: ['Alert unconfirmed', 'The download is still blocked.']
    }[status];
    notice.dataset.status = status;
    notice.querySelector('strong').textContent = title;
    notice.querySelector('span').textContent = detail;
  }

  async function notifyDeveloper() {
    const revision = ++noticeRevision;
    summary.hidden = true;
    notice.hidden = false;
    reportState('sending');
    reporting ??= sendAlert().finally(() => { reporting = undefined; });
    const status = await reporting;
    if (revision === noticeRevision && dialog.open) reportState(status);
  }

  function show(state, title, description, button = '') {
    noticeRevision++;
    notice.hidden = true;
    summary.hidden = false;
    const busy = state === 'loading' || state === 'checking';
    dialog.dataset.state = state;
    dialog.style.setProperty('--arc', state === 'ready' || state === 'loading' ? 0 : 100);
    find('#download-title').textContent = title;
    find('#download-message').textContent = description;
    find('.file-size').textContent = total;
    find('.file-version').textContent = version;
    progress.hidden = state !== 'loading';
    action.textContent = button;
    action.hidden = !button;
    save.hidden = state !== 'ok';
    secondary.textContent = busy ? 'Cancel download' : state === 'ok' ? 'Done' : 'Close';
    if (dialog.open && document.activeElement === action && action.hidden) secondary.focus();
  }

  function ready() {
    show('ready', local ? 'Check your APK' : 'Download Nouri', local
      ? 'Select Nouri.apk from the downloads folder. The file stays on your device.'
      : 'Your browser checks the APK against the published SHA-256 before saving it.',
      local ? 'Choose APK to verify' : 'Download APK');
  }

  function received(bytes) {
    const value = Math.floor(100 * bytes / size);
    progress.setAttribute('aria-valuenow', String(value));
    dialog.style.setProperty('--arc', value);
    find('.file-percent').textContent = value + '%';
    find('.file-size').textContent = megabytes(bytes) + ' / ' + total;
  }

  // One bounded buffer for the Web Crypto digest, even if a server omits Content-Length.
  async function transfer(job) {
    show('loading', 'Downloading Nouri', 'Keep this window open. Verification starts automatically.');
    received(0);
    const timeout = () => setTimeout(() => job.abort(), 45000);
    let timer = timeout();
    try {
      const url = new URL('downloads/' + version + '/Nouri.apk', location.href);
      const response = await fetch(url, {
        signal: job.signal, credentials: 'omit', mode: 'same-origin', redirect: 'error'
      });
      if (response.status !== 200 || !response.body) throw new Error('APK unavailable');
      const reader = response.body.getReader();
      const bytes = new Uint8Array(size);
      let used = 0;
      let last = 0;
      for (;;) {
        const chunk = await reader.read();
        if (chunk.done) break;
        if (used + chunk.value.byteLength > size) throw new Mismatch();
        bytes.set(chunk.value, used);
        used += chunk.value.byteLength;
        if (performance.now() - last > 80 || used === size) {
          clearTimeout(timer);
          timer = timeout();
          received(used);
          last = performance.now();
        }
      }
      if (used !== size) throw new Mismatch();
      return bytes;
    } finally {
      clearTimeout(timer);
    }
  }

  async function verify(file) {
    if (active || !dialog.open) return;
    const job = new AbortController();
    active = job;
    try {
      if (!window.crypto?.subtle || !/^\d+\.\d+\.\d+$/.test(version) ||
          !/^[\da-f]{64}$/.test(checksum) || !Number.isSafeInteger(size) || size < 1) {
        show('failed', 'Verification unavailable', 'Try an updated browser with a secure connection. No file was saved.');
        return;
      }
      if (file && file.size !== size) throw new Mismatch();
      const bytes = file || await transfer(job);
      if (active !== job || !dialog.open) return;
      show('checking', 'Checking SHA-256', 'Comparing this file with the published Nouri release.');
      const data = file ? await file.arrayBuffer() : bytes;
      const result = await crypto.subtle.digest('SHA-256', data);
      if (active !== job || job.signal.aborted || !dialog.open) return;
      const actual = Array.from(new Uint8Array(result), b => b.toString(16).padStart(2, '0')).join('');
      if (actual !== checksum) {
        if (live && !file) {
          show('failed', 'Download blocked', 'The SHA-256 checksum didn’t match. No APK was saved.', 'Try again');
          notifyDeveloper();
          return;
        }
        throw new Mismatch();
      }
      blobURL = URL.createObjectURL(file || new Blob([data], { type: 'application/vnd.android.package-archive' }));
      save.href = blobURL;
      save.textContent = file ? 'Save verified APK' : 'Save APK again';
      show('ok', 'SHA-256 verified', 'Your file matches the published Nouri ' + version + ' preview.');
      if (!file) save.click();
    } catch (error) {
      if (active !== job || !dialog.open) return;
      job.abort();
      if (error instanceof Mismatch) {
        show('failed', 'File mismatch', 'This file differs from Nouri ' + version + '. Do not install it.', 'Try again');
      } else {
        show('failed', 'Check incomplete', 'No APK was saved. Check your connection or try again in another browser.', 'Try again');
      }
    } finally {
      if (active === job) active = null;
    }
  }

  function open(link, start) {
    if (dialog.open) return;
    returnFocus = link;
    ready();
    dialog.showModal();
    if (start && !local) verify();
    else if (start) input.click();
  }
  function cleanUp() {
    noticeRevision++;
    active?.abort();
    active = null;
    if (blobURL) {
      const previous = blobURL;
      // Let the browser take ownership of a save that just started.
      setTimeout(() => URL.revokeObjectURL(previous), 30000);
      blobURL = null;
      save.removeAttribute('href');
    }
  }
  dialog.addEventListener('close', () => {
    cleanUp();
    if (location.hash === '#get') history.replaceState(null, '', location.pathname + location.search);
    returnFocus?.focus({ preventScroll: true });
  });
  window.addEventListener('pagehide', () => {
    if (dialog.open) dialog.close();
    cleanUp();
  });
  action.onclick = () => local ? input.click() : verify();
  secondary.onclick = () => dialog.close();
  input.onchange = () => {
    const file = input.files[0];
    input.value = '';
    if (file) verify(file);
  };
  for (const link of document.querySelectorAll('[data-download]')) {
    link.addEventListener('click', event => {
      if (event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
      event.preventDefault();
      open(link, true);
    });
  }
  function sharedLink() {
    if (location.hash === '#get') open(document.querySelector('#apk'), false);
  }
  window.addEventListener('hashchange', sharedLink);
  sharedLink();
})();
