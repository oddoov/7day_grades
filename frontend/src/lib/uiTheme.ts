export const UI_THEME_STORAGE_KEY = "seven-dg-ui-theme";

// Add a registry entry here and a matching `.shell.theme-${id}` token layer
// under styles/themes/ when introducing another visual system.
export const UI_THEMES = [
  {
    id: "lake",
    name: "湖光",
    description: "通透轻盈",
  },
  {
    id: "classic",
    name: "经典",
    description: "清爽高效",
  },
  {
    id: "human",
    name: "人文",
    description: "温暖从容",
  },
] as const;

export type UiTheme = (typeof UI_THEMES)[number]["id"];

export function getSavedUiTheme(): UiTheme {
  if (typeof window === "undefined") {
    return "lake";
  }
  try {
    const saved = window.localStorage.getItem(UI_THEME_STORAGE_KEY);
    return UI_THEMES.some((theme) => theme.id === saved) ? saved as UiTheme : "lake";
  } catch {
    return "lake";
  }
}

export function saveUiTheme(theme: UiTheme) {
  if (typeof window === "undefined") {
    return;
  }
  try {
    window.localStorage.setItem(UI_THEME_STORAGE_KEY, theme);
  } catch {
    // The in-memory React state still applies the theme when storage is blocked.
  }
}
