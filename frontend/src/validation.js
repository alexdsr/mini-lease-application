// Client-side rules for the application form. They mirror SubmitApplicationRequest on the
// backend (same limits, same messages) so client and server errors read the same.

export const TAX_ID_PATTERN = /^\d{2}-\d{7}$/;
// As loose as Bean Validation's @Email (see D19): something@something, no spaces.
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+$/;
const WHOLE_DOLLARS_PATTERN = /^\d+$/;
export const MIN_AMOUNT_USD = 500;
export const MAX_AMOUNT_USD = 50000;

export const EMPTY_VALUES = {
  businessName: '',
  ownerFullName: '',
  email: '',
  taxId: '',
  equipmentDescription: '',
  amountUsd: '',
};

export const FIELD_NAMES = Object.keys(EMPTY_VALUES);

function text(value) {
  return (value ?? '').trim();
}

function requiredText(value, label, maxLength) {
  const v = text(value);
  if (v === '') return `${label} is required`;
  if (v.length > maxLength) return `${label} must be at most ${maxLength} characters`;
  return undefined;
}

function emailError(value) {
  const v = text(value);
  if (v === '') return 'Email is required';
  if (!EMAIL_PATTERN.test(v)) return 'Enter a valid email address';
  if (v.length > 254) return 'Email must be at most 254 characters';
  return undefined;
}

function taxIdError(value) {
  const v = text(value);
  if (v === '') return 'Tax ID is required';
  if (!TAX_ID_PATTERN.test(v)) return 'Use the format XX-XXXXXXX';
  return undefined;
}

function amountError(value) {
  const v = text(value);
  if (v === '') return 'Amount is required';
  // Digits only: decimals, commas, signs and letters are rejected, never rounded.
  if (!WHOLE_DOLLARS_PATTERN.test(v)) return 'Enter a whole dollar amount';
  const n = Number(v);
  if (n < MIN_AMOUNT_USD || n > MAX_AMOUNT_USD) return 'Amount must be between $500 and $50,000';
  return undefined;
}

/** Returns { field: message } for each invalid field; an empty object means the form is valid. */
export function validate(values) {
  const errors = {
    businessName: requiredText(values.businessName, 'Business name', 200),
    ownerFullName: requiredText(values.ownerFullName, 'Owner full name', 200),
    email: emailError(values.email),
    taxId: taxIdError(values.taxId),
    equipmentDescription: requiredText(values.equipmentDescription, 'Equipment description', 1000),
    amountUsd: amountError(values.amountUsd),
  };
  return Object.fromEntries(Object.entries(errors).filter(([, message]) => message));
}

/** The POST body for a valid form: trimmed text and an integer amount. */
export function toRequestBody(values) {
  return {
    businessName: text(values.businessName),
    ownerFullName: text(values.ownerFullName),
    email: text(values.email),
    taxId: text(values.taxId),
    equipmentDescription: text(values.equipmentDescription),
    amountUsd: Number(text(values.amountUsd)),
  };
}
