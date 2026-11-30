import { cache } from "./api";
import { isDark, savedUi } from "./theme";

/**
 * The app icon, concept K1 from the design: "Open" over "Študent" in the green accent (scripts/icons.py draws the same
 * for public/ and the site). Looks: the original ink and paper, and Liquid Glass light, dark, tinted and clear.
 */
export type IconId = "ink" | "paper" | "glass-light" | "glass-dark" | "glass-tinted" | "glass-clear";
export type IconChoice = IconId | "auto";

interface Look {
  label: string;
  /** background: one colour, or a top-left → bottom-right gradient */
  bg: string | [string, string];
  open: string;
  student: string;
  /** hairline round the edge, so a light icon doesn't melt into a light page */
  ring?: string;
}

const GREEN = "#00A36C";

export const ICONS: Record<IconId, Look> = {
  ink: { label: "Výchozí", bg: "#101012", open: "#F5F5F5", student: GREEN },
  paper: { label: "Světlá", bg: "#FFFFFF", open: "#101012", student: GREEN, ring: "#DBDBDB" },
  "glass-light": { label: "Světlá", bg: ["#FFFFFF", "#ECECF0"], open: "#000000", student: GREEN, ring: "#DBDBDB" },
  "glass-dark": { label: "Tmavá", bg: ["#2C2C30", "#121214"], open: "#F5F5F5", student: GREEN },
  "glass-tinted": { label: "Tónovaná", bg: ["#28282A", "#101012"], open: "rgba(255,255,255,0.55)", student: "#EBEBEB" },
  "glass-clear": { label: "Průhledná", bg: "rgba(255,255,255,0.28)", open: "rgba(255,255,255,0.75)", student: "#FFFFFF", ring: "rgba(255,255,255,0.6)" },
};

export const ICON_GROUPS: { title: string; ids: IconId[] }[] = [
  { title: "Původní", ids: ["ink", "paper"] },
  { title: "Liquid Glass", ids: ["glass-light", "glass-dark", "glass-tinted", "glass-clear"] },
];

const FONT = "-apple-system, 'SF Pro Display', 'Segoe UI', Roboto, Helvetica, Arial, sans-serif";

/** Saved choices from before the green icon (the old "Open SIS" looks) fall back to automatic. */
export const savedIcon = (): IconChoice => {
  const c = cache.get<string>("icon");
  return c && (c === "auto" || c in ICONS) ? (c as IconChoice) : "auto";
};

/** "Automaticky": the brand green with the original look; with the new one, light or dark glass by the theme. */
export function resolveIcon(choice: IconChoice = savedIcon()): IconId {
  if (choice !== "auto") return choice;
  if (savedUi() === "og") return "ink";
  return isDark() ? "glass-dark" : "glass-light";
}

export function iconSvg(id: IconId) {
  const l = ICONS[id];
  const fill = typeof l.bg === "string" ? l.bg : "url(#bg)";
  const grad = typeof l.bg === "string" ? "" : `<defs><linearGradient id="bg" x1="0" y1="0" x2="0.35" y2="1"><stop offset="0" stop-color="${l.bg[0]}"/><stop offset="1" stop-color="${l.bg[1]}"/></linearGradient></defs>`;
  const ring = l.ring ? `<rect x="0.75" y="0.75" width="178.5" height="178.5" rx="39.3" fill="none" stroke="${l.ring}" stroke-width="1.5"/>` : "";
  // The design's 180 px tile: "Open" 42 px regular over "Študent" 32 px extra bold, bottom left.
  return `<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 180 180">${grad}<rect width="180" height="180" rx="40" fill="${fill}"/>${ring}<g font-family="${FONT}"><text x="26" y="106.6" font-size="42" font-weight="400" letter-spacing="-1" fill="${l.open}">Open</text><text x="26" y="143.1" font-size="32" font-weight="800" letter-spacing="-0.8" fill="${l.student}">Študent</text></g></svg>`;
}

export const iconUrl = (id: IconId) => `data:image/svg+xml;charset=utf-8,${encodeURIComponent(iconSvg(id))}`;

/** iOS reads the touch icon when the app is added to the home screen and wants a PNG. */
function pngUrl(id: IconId, size: number): Promise<string> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => {
      const c = document.createElement("canvas");
      c.width = c.height = size;
      c.getContext("2d")!.drawImage(img, 0, 0, size, size);
      resolve(c.toDataURL("image/png"));
    };
    img.onerror = reject;
    img.src = iconUrl(id);
  });
}

let shown: IconId | null = null;

/** Tab icon and the icon a new home-screen shortcut gets. An already installed app keeps the icon it was added with. */
export function applyIcon() {
  const id = resolveIcon();
  if (id === shown) return;
  shown = id;
  for (const el of document.querySelectorAll<HTMLLinkElement>('link[rel="icon"]')) el.remove();
  const link = document.createElement("link");
  link.rel = "icon";
  link.type = "image/svg+xml";
  link.href = iconUrl(id);
  document.head.appendChild(link);
  pngUrl(id, 180)
    .then((url) => {
      if (shown === id) document.querySelector<HTMLLinkElement>('link[rel="apple-touch-icon"]')?.setAttribute("href", url);
    })
    .catch(() => {});
}

export function setIcon(choice: IconChoice) {
  cache.set("icon", choice);
  applyIcon();
}
