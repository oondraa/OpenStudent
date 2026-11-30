import { useEffect, useRef, useState } from "react";
import { browserSupportsWebAuthn, startAuthentication } from "@simplewebauthn/browser";
import { api, cache } from "./api";

const reduced = () => matchMedia("(prefers-reduced-motion: reduce)").matches;

/**
 * The first screen. No e-mail, no password, no school login: "Začít" makes an anonymous account on this device and
 * the school picker follows. A student who already has the app elsewhere signs in with the passkey made there.
 */
export function Login({ onDone }: { onDone: (origin: { x: number; y: number }) => void }) {
  const [state, setState] = useState<"idle" | "start" | "passkey" | "done">("idle");
  const [error, setError] = useState<string | null>(null);
  // Bumped on every failed try, so the shake replays even when the message stays the same.
  const [shake, setShake] = useState(0);
  const startButton = useRef<HTMLButtonElement>(null);
  const passkeyButton = useRef<HTMLButtonElement>(null);
  const canPasskey = browserSupportsWebAuthn();

  const fail = (msg: string) => {
    setState("idle");
    setShake((n) => n + 1);
    setError(msg);
  };

  const finish = (button: HTMLButtonElement | null) => {
    setState("done");
    const r = button!.getBoundingClientRect();
    setTimeout(() => onDone({ x: r.left + r.width / 2, y: r.top + r.height / 2 }), reduced() ? 0 : 320);
  };

  async function start() {
    if (state !== "idle") return;
    setState("start");
    setError(null);
    try {
      await api.authAnon();
      finish(startButton.current);
    } catch (err) {
      fail((err as Error).message === "rate_limited" ? "Moc pokusů najednou. Zkus to za minutku." : "Server teď neodpovídá. Zkus to za chvíli.");
    }
  }

  async function passkey() {
    if (state !== "idle") return;
    setState("passkey");
    setError(null);
    try {
      const optionsJSON = await api.passkeyLoginOptions();
      const response = await startAuthentication({ optionsJSON });
      await api.passkeyLogin(response);
      finish(passkeyButton.current);
    } catch (err) {
      const e = err as Error;
      // Closing the phone's dialog is not an error worth a red message.
      if (e.name === "NotAllowedError" || e.name === "AbortError") return setState("idle");
      fail(
        e.message === "passkey_failed"
          ? "Tenhle passkey neznáme. Možná patří ke smazanému účtu."
          : "Přihlášení passkeyem se nepovedlo. Zkus to znovu.",
      );
    }
  }

  return (
    <main className="login">
      <div className="login-glow" aria-hidden="true">
        <i />
        <i />
      </div>
      <div className="login-inner">
        <img src="/icon.svg" alt="" className="login-icon" />
        <h1 className="wordmark login-wordmark">
          <span className="lw-open">
            <span>
              <span>Open</span>
            </span>
          </span>
          <span className="lw-sis">Študent</span>
        </h1>
        <p className="login-sub">Rozvrh, obědy, volné učebny a cesty po Hradci. Pro všechny školy v Hradci Králové.</p>
        <div className="login-form" key={shake} data-shake={shake > 0}>
          <button ref={startButton} className={`primary login-button ${state === "start" ? "busy" : state === "done" ? "done" : "idle"}`} onClick={start} disabled={state === "passkey"}>
            <span className="lb-label">Začít</span>
            <span className="lb-spinner" aria-hidden="true" />
            <svg className="lb-tick" viewBox="0 0 24 24" aria-hidden="true">
              <path d="M5 12.5l4.5 4.5L19 7.5" />
            </svg>
            <span className="sr-only" aria-live="polite">
              {state === "start" ? "Zakládám" : ""}
            </span>
          </button>
          <p className="field-hint">Bez e-mailu a bez hesla. Vybereš si školu a třídu a hned to jede.</p>
          {canPasskey && (
            <button ref={passkeyButton} type="button" className="sheet-later" onClick={passkey} disabled={state !== "idle"}>
              {state === "passkey" ? "Čekám na passkey…" : "Už mám OpenŠtudent na jiném zařízení"}
            </button>
          )}
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
        </div>
        <p className="fineprint">
          Rozvrhy bereme z veřejných rozvrhů škol. Účet je jen v tomhle zařízení; v Nastavení si přidáš passkey a otevřeš
          ho i jinde. Neoficiální aplikace, není spojená se žádnou školou.
        </p>
      </div>
    </main>
  );
}


/**
 * After signing in: an ember circle grows out of the button over the login, the app mounts underneath while it
 * covers the screen (`onCovered`), the mark and a hello pop in, then the whole thing lifts away into the app.
 */
export function Welcome({ origin, onCovered, onDone }: { origin: { x: number; y: number }; onCovered: () => void; onDone: () => void }) {
  const [phase, setPhase] = useState<"cover" | "hold" | "out">("cover");
  const [name, setName] = useState<string | null>(null);

  useEffect(() => {
    let live = true;
    api
      .me()
      .then((m) => {
        cache.set("me", m);
        if (live) setName(m.name?.split(" ")[0] ?? null);
      })
      .catch(() => {});
    const fast = reduced();
    const timers = [
      setTimeout(() => (setPhase("hold"), onCovered()), fast ? 120 : 640),
      setTimeout(() => setPhase("out"), fast ? 900 : 1900),
      setTimeout(onDone, fast ? 1200 : 2450),
    ];
    return () => {
      live = false;
      timers.forEach(clearTimeout);
    };
  }, []);

  return (
    <div className={`welcome ${phase}`} aria-hidden="true" style={{ "--x": `${origin.x}px`, "--y": `${origin.y}px` } as React.CSSProperties}>
      <div className="welcome-content">
        <div className="welcome-mark">
          <i className="welcome-ring" />
          <i className="welcome-ring" />
          <img src="/icon.svg" alt="" />
        </div>
        <p className="welcome-hello">Vítej{name ? "," : ""}</p>
        {name && <p className="welcome-name">{name}</p>}
      </div>
    </div>
  );
}
