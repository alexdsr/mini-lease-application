// Application statuses as the API returns them, with their display labels.
export const STATUS_LABELS = {
  APPROVED: 'Approved',
  DECLINED: 'Declined',
  PENDING: 'Pending',
  PROCESSING: 'Processing…',
};

export const STATUSES = Object.keys(STATUS_LABELS);

export function statusLabel(status) {
  return STATUS_LABELS[status] ?? status;
}

/** Retry is offered only for Pending applications (D13); the server enforces it again with a 409. */
export function canRetry(status) {
  return status === 'PENDING';
}
