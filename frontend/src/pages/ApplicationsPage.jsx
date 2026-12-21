import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { listApplications } from '../api.js';
import { formatDateTime, formatUsd } from '../format.js';
import { STATUSES, statusLabel } from '../status.js';

const LIST_TIMEOUT_MS = 5000;

/** Newest first, as the server returns it. The status filter lives in `?status=` and is applied server-side. */
export default function ApplicationsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const status = searchParams.get('status') ?? '';
  const [applications, setApplications] = useState(null);
  const [error, setError] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    setApplications(null);
    setError('');
    listApplications(status, AbortSignal.any([controller.signal, AbortSignal.timeout(LIST_TIMEOUT_MS)]))
      .then((response) => {
        if (response.status === 200) setApplications(response.data);
        else setError('Could not load applications.');
      })
      .catch(() => {
        if (!controller.signal.aborted) setError('Could not reach the server.');
      });
    return () => controller.abort();
  }, [status]);

  function onFilterChange(event) {
    const value = event.target.value;
    setSearchParams(value ? { status: value } : {});
  }

  return (
    <section>
      <h2>Applications</h2>
      <label className="filter">
        Status{' '}
        <select value={status} onChange={onFilterChange}>
          <option value="">All</option>
          {STATUSES.map((s) => (
            <option key={s} value={s}>
              {statusLabel(s)}
            </option>
          ))}
        </select>
      </label>

      {error && (
        <p className="notice" role="alert">
          {error}
        </p>
      )}
      {!error && applications === null && <p className="status-line">Loading…</p>}
      {applications?.length === 0 && <p>No applications{status ? ' with this status' : ''}.</p>}
      {applications?.length > 0 && (
        <table className="app-table">
          <thead>
            <tr>
              <th>#</th>
              <th>Business</th>
              <th className="num">Amount</th>
              <th>Status</th>
              <th>Tax ID</th>
              <th>Created</th>
            </tr>
          </thead>
          <tbody>
            {applications.map((app) => (
              <tr key={app.id}>
                <td>
                  <Link to={`/applications/${app.id}`}>{app.id}</Link>
                </td>
                <td>
                  <Link to={`/applications/${app.id}`}>{app.businessName}</Link>
                </td>
                <td className="num">{formatUsd(app.amountUsd)}</td>
                <td>
                  <span className={`badge badge-${app.status.toLowerCase()}`}>{statusLabel(app.status)}</span>
                </td>
                <td>{app.taxIdMasked}</td>
                <td>{formatDateTime(app.createdAt)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
