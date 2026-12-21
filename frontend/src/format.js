export function formatUsd(amount) {
  return `$${amount.toLocaleString('en-US')}`;
}

export function formatDateTime(iso) {
  return iso ? new Date(iso).toLocaleString('en-US') : '—';
}
