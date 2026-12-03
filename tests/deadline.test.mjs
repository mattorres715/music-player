import assert from 'node:assert/strict';
import test from 'node:test';
import { STALL_MS, hardTimeoutMs, stallLimitMs } from '../js/deadline.js';

test('a stalled read gives up after about nine seconds unless a test shortens it', () => {
  assert.equal(STALL_MS, 9000);
  assert.equal(stallLimitMs(), 9000);
  const small = hardTimeoutMs(1000);
  const big = hardTimeoutMs(8 * 1024 * 1024);
  assert.ok(small >= 20000);
  assert.ok(big > small);
  assert.ok(big <= 180000);
});
