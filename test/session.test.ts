import { describe, expect, it } from "vitest";
import { seal, unseal } from "../src/worker/session";

const SECRET = "test-secret-0123456789";

describe("session cookie", () => {
  it("round-trips a session", async () => {
    const s = { userId: "u1", strava: { cislo: "0288", jmeno: "a", heslo: "b" } };
    expect(await unseal(await seal(s, SECRET, "session-cookie"), SECRET, "session-cookie")).toEqual(s);
  });
  it("can't be opened with another secret or purpose, or when tampered with", async () => {
    const t = await seal({ userId: "u1" }, SECRET, "session-cookie");
    expect(await unseal(t, "other-secret", "session-cookie")).toBeNull();
    expect(await unseal(t, SECRET, "webauthn-challenge")).toBeNull();
    expect(await unseal(t.slice(0, -2) + (t.endsWith("A") ? "BB" : "AA"), SECRET, "session-cookie")).toBeNull();
    expect(await unseal("garbage!", SECRET, "session-cookie")).toBeNull();
  });
});
