import type { DecodedJwtClaims } from './types';

function decodeBase64UrlToUtf8(input: string): string {
  const padded = input.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(input.length / 4) * 4, '=');
  if (typeof globalThis.atob === 'function') {
    const bin = globalThis.atob(padded);
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i += 1) {
      bytes[i] = bin.charCodeAt(i);
    }
    return new TextDecoder().decode(bytes);
  }
  return Buffer.from(padded, 'base64').toString('utf8');
}

export function decodeJwtClaims(jwt: string): DecodedJwtClaims {
  const parts = jwt.split('.');
  if (parts.length < 2) {
    throw new Error('Malformed JWT: expected header.payload.signature');
  }
  const raw = decodeBase64UrlToUtf8(parts[1]);
  const parsed = JSON.parse(raw) as Record<string, unknown>;
  if (typeof parsed.sub !== 'string' || parsed.sub.trim().length === 0) {
    throw new Error('JWT missing required subject (sub) claim');
  }
  return {
    sub: parsed.sub,
    email: typeof parsed.email === 'string' ? parsed.email : null,
    name:
      typeof parsed.name === 'string'
        ? parsed.name
        : typeof parsed.preferred_username === 'string'
          ? parsed.preferred_username
          : null,
    exp: typeof parsed.exp === 'number' ? parsed.exp : null,
    aud:
      typeof parsed.aud === 'string' || Array.isArray(parsed.aud)
        ? (parsed.aud as string | string[])
        : null,
    iss: typeof parsed.iss === 'string' ? parsed.iss : null,
  };
}
