import { useEffect, useState } from 'react';
import { useLocation } from 'react-router';
import { getBureauStats } from './api.js';

/**
 * Bureau calls and their cost, from the mock vendor's in-memory counter (resets on restart).
 * Reloads on every route change and whenever `version` changes (after a submit or Retry).
 * No background polling.
 */
export default function CostMeter({ version }) {
  const { pathname } = useLocation();
  const [stats, setStats] = useState(null);

  useEffect(() => {
    const controller = new AbortController();
    getBureauStats(AbortSignal.any([controller.signal, AbortSignal.timeout(3000)]))
      .then((response) => {
        if (response.status === 200) setStats(response.data);
      })
      .catch(() => {
        // Keep the last known value; the meter is informational.
      });
    return () => controller.abort();
  }, [pathname, version]);

  return (
    <p className="cost-meter" title="Mock credit bureau calls since the app started ($1.50 each)">
      Bureau calls: {stats ? stats.calls : '…'} · Cost:{' '}
      {stats ? `$${Number(stats.costUsd).toFixed(2)}` : '…'}
    </p>
  );
}
