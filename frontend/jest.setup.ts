// Global Jest setup for EVORA frontend tests.
jest.mock('@react-native-community/netinfo', () => ({
  addEventListener: jest.fn(() => jest.fn()),
  fetch: jest.fn(async () => ({
    isConnected: true,
    isInternetReachable: true,
    type: 'wifi',
  })),
}));

jest.mock('expo-crypto', () => ({
  randomUUID: jest.fn(() => {
    const crypto = require('node:crypto');
    return crypto.randomUUID();
  }),
  getRandomBytes: jest.fn((len: number) => {
    const crypto = require('node:crypto');
    return new Uint8Array(crypto.randomBytes(len));
  }),
}));
