import { describe, expect, it } from 'vitest';
import { EMPTY_VALUES, FIELD_NAMES, toRequestBody, validate } from './validation.js';

const VALID = {
  businessName: 'Acme Coffee LLC',
  ownerFullName: 'Jane Doe',
  email: 'jane@acme.test',
  taxId: '12-3456789',
  equipmentDescription: 'Espresso machine',
  amountUsd: '25000',
};

function errorFor(field, value) {
  return validate({ ...VALID, [field]: value })[field];
}

describe('validate', () => {
  it('accepts a complete, valid form', () => {
    expect(validate(VALID)).toEqual({});
  });

  it('requires every field', () => {
    const errors = validate(EMPTY_VALUES);
    expect(Object.keys(errors).sort()).toEqual([...FIELD_NAMES].sort());
    expect(errors.businessName).toBe('Business name is required');
    expect(errors.amountUsd).toBe('Amount is required');
  });

  it('treats whitespace-only text as empty', () => {
    expect(errorFor('ownerFullName', '   ')).toBe('Owner full name is required');
  });

  it('enforces maximum lengths', () => {
    expect(errorFor('businessName', 'a'.repeat(200))).toBeUndefined();
    expect(errorFor('businessName', 'a'.repeat(201))).toBe(
      'Business name must be at most 200 characters',
    );
  });

  describe('amount', () => {
    it.each([
      ['500', undefined],
      ['50000', undefined],
      ['25000', undefined],
      [' 25000 ', undefined],
      ['499', 'Amount must be between $500 and $50,000'],
      ['50001', 'Amount must be between $500 and $50,000'],
      ['1200.50', 'Enter a whole dollar amount'],
      ['1200.0', 'Enter a whole dollar amount'],
      ['25,000', 'Enter a whole dollar amount'],
      ['-500', 'Enter a whole dollar amount'],
      ['1e3', 'Enter a whole dollar amount'],
      ['abc', 'Enter a whole dollar amount'],
      ['', 'Amount is required'],
      ['  ', 'Amount is required'],
    ])('%j -> %s', (value, expected) => {
      expect(errorFor('amountUsd', value)).toBe(expected);
    });
  });

  describe('Tax ID', () => {
    it.each(['12-3456789', ' 12-3456789 '])('accepts %j', (value) => {
      expect(errorFor('taxId', value)).toBeUndefined();
    });

    it.each(['123456789', '12-345678', '12-34567890', '1-23456789', 'ab-cdefghi', '12 3456789'])(
      'rejects %j',
      (value) => {
        expect(errorFor('taxId', value)).toBe('Use the format XX-XXXXXXX');
      },
    );
  });

  describe('email', () => {
    it.each(['jane@acme.test', 'a@b'])('accepts %j', (value) => {
      expect(errorFor('email', value)).toBeUndefined();
    });

    it.each(['jane', 'jane@', '@acme.test', 'jane doe@acme.test', 'a@b@c'])('rejects %j', (value) => {
      expect(errorFor('email', value)).toBe('Enter a valid email address');
    });
  });
});

describe('toRequestBody', () => {
  it('trims text and converts the amount to an integer', () => {
    expect(toRequestBody({ ...VALID, businessName: '  Acme  ', amountUsd: ' 500 ' })).toEqual({
      ...VALID,
      businessName: 'Acme',
      amountUsd: 500,
    });
  });
});
