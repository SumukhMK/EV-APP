import { describe, expect, it } from 'vitest';
import { placeFromAddress } from './indiaPlaces';

describe('placeFromAddress', () => {
  it('reads the state, city and PIN of an Aadhaar QR address', () => {
    expect(
      placeFromAddress(
        'S/O Suresh Kumar, 12, MG Road, Indiranagar, Bengaluru, Indiranagar, Bengaluru Urban, Karnataka 560038',
      ),
    ).toEqual({ state: 'Karnataka', city: 'Bengaluru', pinCode: '560038' });
  });

  it('ignores case and maps older spellings to the names the pickers use', () => {
    expect(placeFromAddress('12 MG ROAD, BANGALORE, KARNATAKA - 560001')).toEqual({
      state: 'Karnataka',
      city: 'Bengaluru',
      pinCode: '560001',
    });
    expect(placeFromAddress('Plot 4, Saheed Nagar, Bhubaneswar, Orissa 751007').state).toBe('Odisha');
  });

  it('takes the city nearest the state when a street is named after another place', () => {
    expect(placeFromAddress('45 Hosur Road, Koramangala, Bengaluru, Karnataka 560095').city).toBe('Bengaluru');
  });

  it('does not take a city as the state when both share a word', () => {
    expect(placeFromAddress('Ward 7, Bihar Sharif, Nalanda, Bihar 803101')).toEqual({
      state: 'Bihar',
      city: 'Bihar Sharif',
      pinCode: '803101',
    });
  });

  it('finds the state from a city that only one state has', () => {
    expect(placeFromAddress('Flat 2, Banjara Hills, Hyderabad 500034')).toEqual({
      state: 'Telangana',
      city: 'Hyderabad',
      pinCode: '500034',
    });
  });

  it('leaves out what it cannot match, and takes no PIN from a longer number', () => {
    expect(placeFromAddress('House 9, Some Village, Karnataka')).toEqual({ state: 'Karnataka' });
    expect(placeFromAddress('Phone 9876543210, Nowhere')).toEqual({});
    expect(placeFromAddress('')).toEqual({});
    expect(placeFromAddress(null)).toEqual({});
  });
});
