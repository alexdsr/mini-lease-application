import { describe, expect, it } from 'vitest';
import { STATUSES, canRetry, statusLabel } from './status.js';

describe('canRetry', () => {
  it('allows Retry for PENDING', () => {
    expect(canRetry('PENDING')).toBe(true);
  });

  it.each(['APPROVED', 'DECLINED', 'PROCESSING'])('does not allow Retry for %s', (status) => {
    expect(canRetry(status)).toBe(false);
  });

  it.each([undefined, null, '', 'pending', 'UNKNOWN'])('does not allow Retry for %s', (status) => {
    expect(canRetry(status)).toBe(false);
  });
});

describe('statusLabel', () => {
  it('labels every status, with PROCESSING shown as "Processing…"', () => {
    expect(STATUSES).toEqual(['APPROVED', 'DECLINED', 'PENDING', 'PROCESSING']);
    expect(statusLabel('PROCESSING')).toBe('Processing…');
  });

  it('falls back to the raw value for an unknown status', () => {
    expect(statusLabel('UNKNOWN')).toBe('UNKNOWN');
  });
});
