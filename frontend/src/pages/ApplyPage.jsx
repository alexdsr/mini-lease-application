import { useEffect, useRef, useState } from 'react';
import { getByKey, submitApplication } from '../api.js';
import { EMPTY_VALUES, FIELD_NAMES, toRequestBody, validate } from '../validation.js';

// Only the idempotency key is kept in the browser, never form data (no Tax ID in storage).
const KEY_STORAGE = 'lease.idempotencyKey';
const POST_TIMEOUT_MS = 5000;
const GET_TIMEOUT_MS = 3000;
const POLL_INTERVAL_MS = 500;
const POLL_WINDOW_MS = 10000;

const STATUS_LABELS = {
  APPROVED: 'Approved',
  DECLINED: 'Declined',
  PENDING: 'Pending',
  PROCESSING: 'Processing…',
};

const ALL_TOUCHED = Object.fromEntries(FIELD_NAMES.map((name) => [name, true]));

// Phases:
//   loading  - a stored key was found on load; looking it up
//   editing  - the form is editable (no POST sent with this key yet, or the last one got a 400)
//   sending  - POST in flight
//   polling  - POST timed out or answered PROCESSING; polling by key
//   stuck    - polling window ended without a final result
//   failed   - network error or unexpected server response
//   result   - a final status is shown
const LOCKED_PHASES = ['sending', 'polling', 'stuck', 'failed'];

function readKey() {
  return sessionStorage.getItem(KEY_STORAGE);
}

/** Resolves after ms, or rejects as soon as the signal aborts (clearing the timer). */
function sleep(ms, signal) {
  return new Promise((resolve, reject) => {
    if (signal.aborted) {
      reject(signal.reason);
      return;
    }
    const timer = setTimeout(resolve, ms);
    signal.addEventListener(
      'abort',
      () => {
        clearTimeout(timer);
        reject(signal.reason);
      },
      { once: true },
    );
  });
}

function formatUsd(amount) {
  return `$${amount.toLocaleString('en-US')}`;
}

export default function ApplyPage() {
  const [values, setValues] = useState(EMPTY_VALUES);
  const [touched, setTouched] = useState({});
  const [errors, setErrors] = useState({});
  const [phase, setPhase] = useState(() => (readKey() ? 'loading' : 'editing'));
  const [result, setResult] = useState(null);
  const [notice, setNotice] = useState('');
  // The body last POSTed with the current key, kept in memory only so "Try again" can replay it.
  const [sentBody, setSentBody] = useState(null);

  // Aborted on unmount: cancels in-flight requests and polling timers. StrictMode's extra
  // mount/unmount therefore can't leave a second polling loop running.
  const lifeRef = useRef(null);
  // The life signal of the request or polling loop in progress, set synchronously so a double
  // click can't start a second request before React re-renders. Tied to the mount, so a task
  // aborted by StrictMode's extra unmount doesn't block the remount.
  const busyRef = useRef(null);

  useEffect(() => {
    const life = new AbortController();
    lifeRef.current = life;
    const key = readKey();
    if (key) {
      runExclusive((signal) => recover(key, signal));
    }
    return () => life.abort();
  }, []);

  async function runExclusive(task) {
    const signal = lifeRef.current.signal;
    if (busyRef.current === signal) return;
    busyRef.current = signal;
    try {
      await task(signal);
    } finally {
      if (busyRef.current === signal) busyRef.current = null;
    }
  }

  async function safeGetByKey(key, signal) {
    try {
      return await getByKey(key, AbortSignal.any([signal, AbortSignal.timeout(GET_TIMEOUT_MS)]));
    } catch {
      return null;
    }
  }

  function showResult(application) {
    setResult(application);
    setPhase('result');
  }

  async function handleApplication(application, key, signal) {
    if (application.status === 'PROCESSING') {
      await poll(key, signal);
    } else {
      showResult(application);
    }
  }

  // Refresh recovery: the key is stored but the form data is not.
  async function recover(key, signal) {
    const response = await safeGetByKey(key, signal);
    if (signal.aborted) return;
    if (response?.status === 200) {
      await handleApplication(response.data, key, signal);
    } else {
      // Nothing stored under this key (never sent, or rejected with a 400). Keep the key.
      setPhase('editing');
    }
  }

  async function poll(key, signal) {
    setPhase('polling');
    const deadline = Date.now() + POLL_WINDOW_MS;
    while (Date.now() < deadline) {
      try {
        await sleep(POLL_INTERVAL_MS, signal);
      } catch {
        return; // unmounted
      }
      const response = await safeGetByKey(key, signal);
      if (signal.aborted) return;
      if (response?.status === 200 && response.data.status !== 'PROCESSING') {
        showResult(response.data);
        return;
      }
    }
    setPhase('stuck');
  }

  async function send(body, signal) {
    let key = readKey();
    if (!key) {
      key = crypto.randomUUID();
      sessionStorage.setItem(KEY_STORAGE, key);
    }
    setSentBody(body);
    setNotice('');
    setPhase('sending');
    try {
      const response = await submitApplication(
        body,
        key,
        AbortSignal.any([signal, AbortSignal.timeout(POST_TIMEOUT_MS)]),
      );
      if (signal.aborted) return;
      if (response.status === 200 || response.status === 201) {
        await handleApplication(response.data, key, signal);
      } else if (response.status === 400) {
        applyServerErrors(response.data);
      } else {
        setNotice('The server could not process the application. Try again.');
        setPhase('failed');
      }
    } catch (error) {
      if (signal.aborted) return;
      if (error?.name === 'TimeoutError') {
        // The request may still have reached the server: look it up instead of re-sending.
        await poll(key, signal);
      } else {
        setNotice('Could not reach the server. Check your connection and try again.');
        setPhase('failed');
      }
    }
  }

  // A 400 means nothing was stored: unlock the form and keep the same key for the next submit.
  function applyServerErrors(data) {
    const fieldErrors = {};
    let general = '';
    for (const { field, message } of data?.errors ?? []) {
      if (FIELD_NAMES.includes(field)) fieldErrors[field] = message;
      else general = message;
    }
    setErrors(fieldErrors);
    setTouched(ALL_TOUCHED);
    setNotice(general || (Object.keys(fieldErrors).length ? '' : 'The application was rejected.'));
    setSentBody(null);
    setPhase('editing');
  }

  function onChange(event) {
    const { name, value } = event.target;
    const next = { ...values, [name]: value };
    setValues(next);
    if (touched[name]) {
      setErrors((prev) => ({ ...prev, [name]: validate(next)[name] }));
    }
  }

  function onBlur(event) {
    const { name } = event.target;
    setTouched((prev) => ({ ...prev, [name]: true }));
    setErrors((prev) => ({ ...prev, [name]: validate(values)[name] }));
  }

  function onSubmit(event) {
    event.preventDefault();
    if (phase !== 'editing') return;
    const found = validate(values);
    setErrors(found);
    setTouched(ALL_TOUCHED);
    if (Object.keys(found).length > 0) return;
    runExclusive((signal) => send(toRequestBody(values), signal));
  }

  function onTryAgain() {
    if (sentBody) {
      // Same key, same body: the server replays an existing application without a bureau call.
      runExclusive((signal) => send(sentBody, signal));
    } else {
      // Recovered after a refresh: no body in memory, so look the key up again.
      runExclusive((signal) => poll(readKey(), signal));
    }
  }

  // Only offered when nothing is in flight (stuck, failed or result).
  function onNewApplication() {
    sessionStorage.removeItem(KEY_STORAGE);
    setValues(EMPTY_VALUES);
    setTouched({});
    setErrors({});
    setResult(null);
    setNotice('');
    setSentBody(null);
    setPhase('editing');
  }

  if (phase === 'loading') {
    return <p className="status-line">Checking your last application…</p>;
  }

  if (phase === 'result' && result) {
    return <ResultCard application={result} onNewApplication={onNewApplication} />;
  }

  const locked = LOCKED_PHASES.includes(phase);
  // After a refresh mid-submit the key is known but the form data is not, so hide the empty form.
  const showForm = phase === 'editing' || sentBody !== null;

  return (
    <section>
      <h2>Apply for an equipment lease</h2>
      {showForm && (
        <form onSubmit={onSubmit} noValidate className="lease-form">
          <Field label="Business name" name="businessName" {...fieldProps('businessName')} />
          <Field label="Owner full name" name="ownerFullName" {...fieldProps('ownerFullName')} />
          <Field label="Email" name="email" type="email" {...fieldProps('email')} />
          <Field label="Tax ID" name="taxId" placeholder="XX-XXXXXXX" {...fieldProps('taxId')} />
          <Field
            label="Equipment description"
            name="equipmentDescription"
            multiline
            {...fieldProps('equipmentDescription')}
          />
          <Field
            label="Amount (USD, whole dollars)"
            name="amountUsd"
            inputMode="numeric"
            placeholder="e.g. 25000"
            {...fieldProps('amountUsd')}
          />
          {phase === 'editing' && (
            <button type="submit" className="primary">
              Submit application
            </button>
          )}
        </form>
      )}

      {(phase === 'sending' || phase === 'polling') && (
        <p className="status-line" role="status">
          <span className="spinner" aria-hidden="true" /> Checking credit… this takes a few seconds.
        </p>
      )}
      {phase === 'stuck' && (
        <p className="notice" role="status">
          Still processing. Check the Applications page in a moment, or try again.
        </p>
      )}
      {notice && (
        <p className="notice" role="alert">
          {notice}
        </p>
      )}
      {(phase === 'stuck' || phase === 'failed') && (
        <div className="actions">
          <button type="button" className="primary" onClick={onTryAgain}>
            Try again
          </button>
          <button type="button" onClick={onNewApplication}>
            New application
          </button>
        </div>
      )}
    </section>
  );

  function fieldProps(name) {
    return {
      value: values[name],
      error: touched[name] ? errors[name] : undefined,
      readOnly: locked,
      onChange,
      onBlur,
    };
  }
}

function Field({ label, name, error, multiline, ...inputProps }) {
  const id = `field-${name}`;
  const errorId = `${id}-error`;
  const shared = {
    id,
    name,
    'aria-invalid': error ? 'true' : undefined,
    'aria-describedby': error ? errorId : undefined,
    ...inputProps,
  };
  return (
    <div className={`field${error ? ' has-error' : ''}`}>
      <label htmlFor={id}>{label}</label>
      {multiline ? <textarea rows={3} {...shared} /> : <input type="text" {...shared} />}
      {error && (
        <p id={errorId} className="field-error">
          {error}
        </p>
      )}
    </div>
  );
}

function ResultCard({ application, onNewApplication }) {
  const status = application.status;
  return (
    <section className="result-card">
      <h2>
        Application #{application.id}{' '}
        <span className={`badge badge-${status.toLowerCase()}`}>{STATUS_LABELS[status] ?? status}</span>
      </h2>
      <p className="reason">{application.reason}</p>
      <dl>
        <dt>Business</dt>
        <dd>{application.businessName}</dd>
        <dt>Amount</dt>
        <dd>{formatUsd(application.amountUsd)}</dd>
        <dt>Tax ID</dt>
        <dd>{application.taxIdMasked}</dd>
        {application.creditScore != null && (
          <>
            <dt>Credit score</dt>
            <dd>{application.creditScore}</dd>
          </>
        )}
      </dl>
      <button type="button" className="primary" onClick={onNewApplication}>
        New application
      </button>
    </section>
  );
}
