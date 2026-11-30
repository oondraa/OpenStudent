import { useState } from "react";
import { api, cache, type Me } from "./api";
import { Section } from "./ui";
import type { LunchPlace } from "../shared/types";

/** The answers, worded for the student's school (its own canteen, or Hradecká when the school goes there). */
function options(me: Me): { value: LunchPlace; label: string }[] {
  const school = me.school?.canteen;
  const atHradecka = school?.id === "jidelna-hradecka";
  return [
    { value: "school", label: atHradecka ? "Ano, do Jídelny Hradecká se školou" : school ? "Ano, do školní jídelny" : "Ano, ve škole" },
    ...(atHradecka ? [] : [{ value: "hradecka" as const, label: "Ano, do Jídelny Hradecká" }]),
    { value: "other", label: "Ano, ale jinam" },
    { value: "none", label: "Ne, na obědy nechodím" },
  ];
}

/**
 * "Chodíš na obědy?" Not everyone at a school eats in its canteen: the answer picks the menu and the crowd the app
 * shows, and (summed per school, never per student) tells the forecast how many students really eat there.
 */
export function LunchPlaceSection({ me, onSaved, onError, title = "Chodíš na obědy?" }: {
  me: Me;
  onSaved: () => void;
  onError: (e: unknown) => boolean;
  title?: string;
}) {
  const [busy, setBusy] = useState<LunchPlace | null>(null);
  const [failed, setFailed] = useState(false);

  async function pick(lunch: LunchPlace) {
    setBusy(lunch);
    setFailed(false);
    try {
      await api.setProfile({ lunch });
      cache.set("me", { ...me, lunch });
      // The menu and the crowd depend on it.
      cache.set("canteen", null);
      cache.set("canteen-crowd", null);
      onSaved();
    } catch (e) {
      if (!onError(e)) setFailed(true);
    } finally {
      setBusy(null);
    }
  }

  return (
    <Section
      title={title}
      footer={failed ? "Nepodařilo se uložit, zkus to znovu." : "Podle toho ukážeme jídelníček a jak plno bude. Kolik lidí kam chodí, počítáme jen souhrnně za školu."}
    >
      {options(me).map((o) => (
        <button key={o.value} className="row more-row" role="radio" aria-checked={me.lunch === o.value} disabled={!!busy} onClick={() => pick(o.value)}>
          <span className="row-main">
            <span className="row-title">{busy === o.value ? "Ukládám…" : o.label}</span>
          </span>
          {me.lunch === o.value && (
            <svg className="row-check" viewBox="0 0 24 24" aria-hidden="true">
              <path d="M5 12.5l4.5 4.5L19 7.5" />
            </svg>
          )}
        </button>
      ))}
    </Section>
  );
}
