// @ts-nocheck
import React from 'react';
import { Text } from 'react-native';
import TestRenderer, { act } from 'react-test-renderer';

jest.mock('../src/storage', () => ({ storage: { get: jest.fn(), set: jest.fn(), del: jest.fn() } }));
jest.mock('expo-local-authentication', () => ({ hasHardwareAsync: jest.fn(), isEnrolledAsync: jest.fn(), authenticateAsync: jest.fn() }));
jest.mock('../src/auth', () => { const logout = jest.fn(); return { useAuth: () => ({ username: 'karim', logout }), __logout: logout }; });
jest.mock('../src/theme', () => ({ useTheme: () => ({ bg: '#fff', text2: '#666', ink: '#000', surface: '#fff', line: '#ccc', accent: '#e8590c', accentText: '#fff', bad: '#c00' }) }));
jest.mock('../src/ui', () => { const { Text, Pressable } = require('react-native'); return {
  H1: ({ children }: any) => <Text>{children}</Text>, P: ({ children }: any) => <Text>{children}</Text>,
  Button: ({ label, onPress }: any) => <Pressable accessibilityLabel={label} onPress={onPress}><Text>{label}</Text></Pressable> }; });

import { BiometricGate } from '../src/biometric';
const mockStorage = require('../src/storage').storage as Record<string, jest.Mock>;
const mockLA = require('expo-local-authentication') as Record<string, jest.Mock>;
const mockLogout = require('../src/auth').__logout as jest.Mock;
const flush = () => act(async () => { await new Promise(r => setTimeout(r, 0)); });
const labels = (r: TestRenderer.ReactTestRenderer) => r.root.findAll(n => typeof n.props.accessibilityLabel === 'string').map(n => n.props.accessibilityLabel);
const hasText = (r: TestRenderer.ReactTestRenderer, t: string) => r.root.findAll(n => n.type === Text && n.props.children === t).length > 0;
async function mount() { let r!: TestRenderer.ReactTestRenderer; await act(async () => { r = TestRenderer.create(<BiometricGate><Text>CONTENU</Text></BiometricGate>); }); await flush(); return r; }

beforeEach(() => { jest.clearAllMocks(); mockLA.hasHardwareAsync.mockResolvedValue(true); mockLA.isEnrolledAsync.mockResolvedValue(true); mockLA.authenticateAsync.mockResolvedValue({ success: false }); mockStorage.del.mockResolvedValue(undefined); });

test('storage throws (the original bug): lock screen disappears, app usable', async () => {
  mockStorage.get.mockRejectedValue(new Error('Invalid key'));
  const r = await mount(); expect(hasText(r, 'Application verrouillée')).toBe(false); expect(hasText(r, 'CONTENU')).toBe(true);
});
test('lock disabled: no lock screen', async () => {
  mockStorage.get.mockResolvedValue(null); const r = await mount(); expect(hasText(r, 'Application verrouillée')).toBe(false);
});
test('enabled but no sensor: lock switched off, app usable', async () => {
  mockStorage.get.mockResolvedValue('1'); mockLA.hasHardwareAsync.mockResolvedValue(false);
  const r = await mount(); expect(hasText(r, 'Application verrouillée')).toBe(false); expect(mockStorage.del).toHaveBeenCalled();
});
test('enabled but nothing enrolled: lock switched off', async () => {
  mockStorage.get.mockResolvedValue('1'); mockLA.isEnrolledAsync.mockResolvedValue(false);
  const r = await mount(); expect(hasText(r, 'Application verrouillée')).toBe(false);
});
test('enabled, prompt cancelled: both buttons visible, sign-out works', async () => {
  mockStorage.get.mockResolvedValue('1');
  const r = await mount(); expect(hasText(r, 'Application verrouillée')).toBe(true);
  expect(labels(r)).toEqual(expect.arrayContaining(['Déverrouiller', 'Se déconnecter']));
  await act(async () => { r.root.findAll(n => n.props.accessibilityLabel === 'Se déconnecter')[0].props.onPress(); }); expect(mockLogout).toHaveBeenCalled();
});
test('enabled, prompt succeeds: unlocked', async () => {
  mockStorage.get.mockResolvedValue('1'); mockLA.authenticateAsync.mockResolvedValue({ success: true });
  const r = await mount(); expect(hasText(r, 'Application verrouillée')).toBe(false);
});
test('sensor throws during prompt: lock off, app usable', async () => {
  mockStorage.get.mockResolvedValue('1'); mockLA.authenticateAsync.mockRejectedValue(new Error('boom'));
  const r = await mount(); expect(hasText(r, 'Application verrouillée')).toBe(false);
});
