import { useEffect, useRef, useState } from 'react';
import { Link, useParams } from 'react-router';
import { getApplication, retryApplication } from '../api.js';
import { formatDateTime, formatUsd } from '../format.js';
import { canRetry, statusLabel } from '../status.js';

const GET_TIMEOUT_MS = 3000;
// The server's bureau deadline is 2 s, so a Retry normally answers well within this.
const RETRY_TIMEOUT_MS = 5000;

// view: loading | loaded | notFound | error
export default function DetailPage({ onBureauCall }) {
  const { id } = useParams();
  const [view, setView] = useState('loading');
  const [application, setApplication] = useState(null);
  const [notice, setNotice] = useState('');
  const [retrying, setRetrying] = useState(false);

  // Aborted on unmount or when the id changes, cancelling in-flight requests.
  const lifeRef = useRef(null);
  // Set synchronously so a double click can't send a second Retry before React re-renders.
  const retryingRef = useRef(false);

  useEffect(() => {
    const life = new AbortController();
    lifeRef.current = life;
    setView('loading');
    setApplication(null);
    setNotice('');
    load(life.signal);
    return () => life.abort();
  }, [id]);

  async function load(signal) {
    try {
      const response = await getApplication(id, AbortSignal.any([signal, AbortSignal.timeout(GET_TIMEOUT_MS)]));
      if (signal.aborted) return;
      if (response.status === 200) {
        setApplication(response.data);
        setView('loaded');
      } else if (response.status === 404 || response.status === 400) {
        setView('notFound');
      } else {
        setView((current) => (current === 'loaded' ? current : 'error'));
        setNotice('Could not load the application.');
      }
    } catch {
      if (signal.aborted) return;
      setView((current) => (current === 'loaded' ? current : 'error'));
      setNotice('Could not reach the server.');
    }
  }

  async function onRetry() {
    if (retryingRef.current) return;
    retryingRef.current = true;
    setRetrying(true);
    setNotice('');
    const signal = lifeRef.current.signal;
    try {
      const response = await retryApplication(id, AbortSignal.any([signal, AbortSignal.timeout(RETRY_TIMEOUT_MS)]));
      if (signal.aborted) return;
      if (response.status === 200) {
        setApplication(response.data);
        onBureauCall?.();
      } else if (response.status === 409) {
        // Already decided or another Retry is running: show the server's message and the current state.
        setNotice(response.data?.errors?.[0]?.message ?? 'This application cannot be retried right now.');
        await load(signal);
      } else if (response.status === 404) {
        setView('notFound');
      } else {
        setNotice('The server could not process the Retry. Try again.');
        await load(signal);
      }
    } catch {
      if (signal.aborted) return;
      // Timed out or network error: the Retry may still have reached the server, so reload instead of re-sending.
      setNotice('No answer from the server. Showing the latest saved state.');
      onBureauCall?.();
      await load(signal);
    } finally {
      retryingRef.current = false;
      if (!signal.aborted) setRetrying(false);
    }
  }

  function onRefresh() {
    setNotice('');
    load(lifeRef.current.signal);
  }

  if (view === 'loading') {
    return <p className="status-line">Loading application…</p>;
  }
  if (view === 'notFound') {
    return (
      <section>
        <p className="notice">Application not found.</p>
        <Link to="/applications">Back to applications</Link>
      </section>
    );
  }
  if (view === 'error') {
    return (
      <section>
        <p className="notice" role="alert">
          {notice}
        </p>
        <div className="actions">
          <button type="button" onClick={onRefresh}>
            Try again
          </button>
          <Link to="/applications">Back to applications</Link>
        </div>
      </section>
    );
  }

  const app = application;
  return (
    <section className="result-card">
      <p>
        <Link to="/applications">← Applications</Link>
      </p>
      <h2>
        Application #{app.id}{' '}
        <span className={`badge badge-${app.status.toLowerCase()}`}>{statusLabel(app.status)}</span>
      </h2>
      {app.reason && <p className="reason">{app.reason}</p>}
      {app.status === 'PROCESSING' && <p>The credit check is still running. Refresh in a moment.</p>}
      {notice && (
        <p className="notice" role="alert">
          {notice}
        </p>
      )}
      <dl>
        <dt>Business</dt>
        <dd>{app.businessName}</dd>
        <dt>Owner</dt>
        <dd>{app.ownerFullName}</dd>
        <dt>Email</dt>
        <dd>{app.email}</dd>
        <dt>Tax ID</dt>
        <dd>{app.taxIdMasked}</dd>
        <dt>Equipment</dt>
        <dd className="pre-wrap">{app.equipmentDescription}</dd>
        <dt>Amount</dt>
        <dd>{formatUsd(app.amountUsd)}</dd>
        <dt>Credit score</dt>
        <dd>{app.creditScore ?? '—'}</dd>
        <dt>Bureau attempts</dt>
        <dd>{app.bureauAttempts}</dd>
        <dt>Created</dt>
        <dd>{formatDateTime(app.createdAt)}</dd>
        <dt>Updated</dt>
        <dd>{formatDateTime(app.updatedAt)}</dd>
        <dt>Decided</dt>
        <dd>{formatDateTime(app.decidedAt)}</dd>
      </dl>
      <div className="actions">
        {canRetry(app.status) && (
          <button type="button" className="primary" onClick={onRetry} disabled={retrying}>
            {retrying ? 'Retrying…' : 'Retry decision'}
          </button>
        )}
        {app.status === 'PROCESSING' && (
          <button type="button" onClick={onRefresh}>
            Refresh
          </button>
        )}
      </div>
      {retrying && (
        <p className="status-line" role="status">
          <span className="spinner" aria-hidden="true" /> Checking credit… this takes a few seconds.
        </p>
      )}
    </section>
  );
}
