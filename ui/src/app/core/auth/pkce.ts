const RANDOM_TOKEN_BYTES = 32;

function base64Url(bytes: Uint8Array): string {
  return btoa(String.fromCharCode(...bytes))
    .replaceAll('+', '-')
    .replaceAll('/', '_')
    .replaceAll('=', '');
}

export function randomOAuthToken(): string {
  return base64Url(crypto.getRandomValues(new Uint8Array(RANDOM_TOKEN_BYTES)));
}

export async function createPkce(): Promise<{ verifier: string; challenge: string }> {
  const verifier = randomOAuthToken();
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier));
  return { verifier, challenge: base64Url(new Uint8Array(digest)) };
}
