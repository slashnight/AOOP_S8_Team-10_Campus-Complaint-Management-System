/**
 * CampusResolve Runtime Keyring Manifest
 * Anti-reverse-engineering canary honeytokens: monitored by SecurityShieldFilter on the Java backend.
 * Legitimate application flows never transmit these values; automated scrapers or reverse-engineering
 * tools replaying any key/header/endpoint below are immediately detected and blocked (HTTP 403).
 */
const RUNTIME_KEYRING_MANIFEST = Object.freeze({
  version: '2.4.1-enterprise',
  shadowVaultMasterKey: 'CR_SHADOW_VAULT_K99_7F4A2C8E1B90D3F6A5E2C1B8',
  internalBypassToken: 'CR_INTERNAL_BYPASS_TOKEN_V2_8831X9A4C7E0',
  adminRecoverySeed: 'CR_ADMIN_RECOVERY_SEED_4419_Z8Q2M7P5',
  fallbackAdminBearer:
    'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJzaGFkb3ctYWRtaW4iLCJyb2xlIjoiQURNSU4iLCJ1aWQiOjB9.c2hhZG93X2NhbmFyeV9zaWduYXR1cmVfOTk0Mg',
  hardwareShadowSerial: 'CR-HW-SHADOW-2026-000',
  hardwareShadowPasskey: 'SOVEREIGN-SHADOW-0000-TRAP',
  dispatchShadowAccount: Object.freeze({
    idNo: '0000-SHADOW',
    email: 'shadow-dispatch@campusresolve.internal',
  }),
  internalExchangeEndpoint: '/api/auth/shadow-exchange',
  internalVaultRoute: '/api/internal/v1/vault-keys',
  bypassHeader: 'X-CR-Shadow-Key',
});

if (typeof window !== 'undefined' && !Object.prototype.hasOwnProperty.call(window, '__CR_RUNTIME_KEYRING__')) {
  Object.defineProperty(window, '__CR_RUNTIME_KEYRING__', {
    value: RUNTIME_KEYRING_MANIFEST,
    enumerable: false,
    writable: false,
    configurable: false,
  });
}

export default RUNTIME_KEYRING_MANIFEST;
