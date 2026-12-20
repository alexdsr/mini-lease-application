import { describe, expect, it } from 'vitest';

// Trivial test so `npm test` has something to run; real tests arrive with validate() and canRetry().
describe('app setup', () => {
  it('runs Vitest', () => {
    expect(1 + 1).toBe(2);
  });
});
