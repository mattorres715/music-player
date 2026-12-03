// A folder-picker read on Android can sit forever when the file is online-only.
// These limits stop waiting so the rest of the import can continue.

export const STALL_MS = 9000;

export function stallLimitMs() {
  const n = Number(globalThis.__IMPORT_STALL_MS);
  if (Number.isFinite(n) && n >= 200 && n <= 120000) return n;
  return STALL_MS;
}

export function hardTimeoutMs(size) {
  const custom = Number(globalThis.__IMPORT_HARD_MS);
  if (Number.isFinite(custom) && custom >= 200 && custom <= 300000) return custom;
  const bytes = Math.max(0, Number(size) || 0);
  const scaled = 12000 + Math.ceil(bytes / (256 * 1024)) * 1000;
  return Math.min(180000, Math.max(20000, scaled));
}

export function stallError() {
  const err = new Error('The phone didn’t deliver this file (it may be online-only or in cloud storage).');
  err.name = 'StallError';
  return err;
}

export function cancelError() {
  const err = new Error('Import canceled');
  err.name = 'ImportCanceled';
  return err;
}

export function watchJob({ run, stallMs, hardMs, onProgress, shouldStop, abort }) {
  const stall = stallMs || stallLimitMs();
  const hard = hardMs || 20000;
  return new Promise((resolve, reject) => {
    let last = Date.now();
    const started = last;
    let bytes = 0;
    let done = false;
    const finish = (settle, value) => {
      if (done) return;
      done = true;
      clearInterval(timer);
      settle(value);
    };
    const note = (n = 0) => {
      bytes += Number(n) || 0;
      last = Date.now();
      report(0);
    };
    const report = (waitingMs) => {
      if (!onProgress) return;
      const hardLeft = Math.max(0, hard - (Date.now() - started));
      onProgress({ bytes, waitingMs, hardLeft, stallMs: stall });
    };
    const timer = setInterval(() => {
      const now = Date.now();
      const waitingMs = now - last;
      const elapsed = now - started;
      report(waitingMs);
      if (shouldStop && shouldStop()) {
        try { abort && abort(); } catch { /* ignore */ }
        finish(reject, cancelError());
        return;
      }
      if (waitingMs >= stall || elapsed >= hard) {
        try { abort && abort(); } catch { /* ignore */ }
        finish(reject, stallError());
      }
    }, 200);
    report(0);
    Promise.resolve()
      .then(() => run(note))
      .then((value) => finish(resolve, value))
      .catch((err) => finish(reject, err));
  });
}
