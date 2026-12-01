// Passkeys (WebAuthn): the only way to bring an anonymous account to another device. No e-mail, no password: the
// phone's own lock (fingerprint, face, PIN) proves it's the same student. The challenge of a ceremony lives in a
// short sealed cookie, so the server keeps nothing between the two steps.
import {
  generateAuthenticationOptions,
  generateRegistrationOptions,
  verifyAuthenticationResponse,
  verifyRegistrationResponse,
  type AuthenticationResponseJSON,
  type RegistrationResponseJSON,
} from "@simplewebauthn/server";
import { isoBase64URL } from "@simplewebauthn/server/helpers";

export const RP_NAME = "OpenŠtudent";
export const CHALLENGE_TTL = 5 * 60_000;

/** What the challenge cookie holds: the challenge, what it is for and (registration) whose account. */
export interface Challenge {
  challenge: string;
  kind: "register" | "login";
  userId?: string;
  expires: number;
}

interface PasskeyRow {
  id: string;
  user_id: string;
  public_key: string;
  counter: number;
  transports: string;
}

/**
 * The Android app (android/, signed with the key in public/.well-known/assetlinks.json): Credential Manager signs
 * with this origin instead of the site's. Same rpID, same passkeys.
 */
export const ANDROID_ORIGIN = "android:apk-key-hash:NctW8TGgdah764hq_4XnqEKgX8r5q6pbURGpdPmel2I";

/** rpID and origin come from the request: the same code works on localhost and on the Worker's domain. */
export function relyingParty(url: string) {
  const u = new URL(url);
  return { rpID: u.hostname, origin: [u.origin, ANDROID_ORIGIN] };
}

/** A short name of the device from its user agent, for the list in Settings. */
export function deviceLabel(ua: string | undefined): string {
  const s = ua ?? "";
  if (/iPhone/.test(s)) return "iPhone";
  if (/iPad/.test(s)) return "iPad";
  if (/Android/.test(s)) return "Android";
  if (/Macintosh/.test(s)) return "Mac";
  if (/Windows/.test(s)) return "Windows";
  if (/Linux/.test(s)) return "Linux";
  return "Zařízení";
}

export async function registrationOptions(db: D1Database, url: string, userId: string, displayName: string) {
  const { rpID } = relyingParty(url);
  const existing = await db.prepare("SELECT id, transports FROM passkeys WHERE user_id = ?").bind(userId).all<{ id: string; transports: string }>();
  return generateRegistrationOptions({
    rpName: RP_NAME,
    rpID,
    userID: new TextEncoder().encode(userId),
    userName: displayName,
    userDisplayName: displayName,
    attestationType: "none",
    // Discoverable: signing in on a new device needs no username, the passkey itself says which account.
    authenticatorSelection: { residentKey: "required", userVerification: "preferred" },
    excludeCredentials: existing.results.map((p) => ({ id: p.id, transports: JSON.parse(p.transports) })),
  });
}

export async function finishRegistration(db: D1Database, url: string, ch: Challenge, response: RegistrationResponseJSON, label: string) {
  const { rpID, origin } = relyingParty(url);
  const v = await verifyRegistrationResponse({ response, expectedChallenge: ch.challenge, expectedOrigin: origin, expectedRPID: rpID, requireUserVerification: false });
  if (!v.verified) return false;
  const { credential } = v.registrationInfo;
  await db
    .prepare("INSERT OR REPLACE INTO passkeys (id, user_id, public_key, counter, transports, label, created) VALUES (?, ?, ?, ?, ?, ?, ?)")
    .bind(credential.id, ch.userId, isoBase64URL.fromBuffer(credential.publicKey), credential.counter, JSON.stringify(credential.transports ?? []), label, Date.now())
    .run();
  return true;
}

export function loginOptions(url: string) {
  return generateAuthenticationOptions({ rpID: relyingParty(url).rpID, userVerification: "preferred" });
}

/** The account a passkey signs into, or null. */
export async function finishLogin(db: D1Database, url: string, ch: Challenge, response: AuthenticationResponseJSON): Promise<string | null> {
  const row = await db.prepare("SELECT id, user_id, public_key, counter, transports FROM passkeys WHERE id = ?").bind(response.id).first<PasskeyRow>();
  if (!row) return null;
  const { rpID, origin } = relyingParty(url);
  const v = await verifyAuthenticationResponse({
    response,
    expectedChallenge: ch.challenge,
    expectedOrigin: origin,
    expectedRPID: rpID,
    requireUserVerification: false,
    credential: { id: row.id, publicKey: isoBase64URL.toBuffer(row.public_key), counter: row.counter, transports: JSON.parse(row.transports) },
  });
  if (!v.verified) return null;
  await db.prepare("UPDATE passkeys SET counter = ?, last_used = ? WHERE id = ?").bind(v.authenticationInfo.newCounter, Date.now(), row.id).run();
  return row.user_id;
}
