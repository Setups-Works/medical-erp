import { createContext, useContext, useMemo } from "react";
import { useColorScheme } from "react-native";
import { dark, light } from "./tokens";

export type Accent = keyof typeof light.accents;
export type Tint = keyof typeof light.tints;

const themeOf = (isDark: boolean, accent: Accent) => {
  const scheme = isDark ? dark : light;
  return {
    isDark,
    tints: scheme.tints,
    shadowPop: scheme.shadowPop,
    colors: { ...scheme.colours, accent: scheme.accents[accent].color, accentWash: scheme.accents[accent].wash, accentLine: scheme.accents[accent].line },
  };
};
export type Theme = ReturnType<typeof themeOf>;
export type ColorName = keyof Theme["colors"];

const ThemeContext = createContext<Theme | null>(null);

/** Follows the phone's light or dark setting. `accent` is the business's own colour (Settings → Appearance). */
export function ThemeProvider({ accent = "green", scheme, children }: { accent?: Accent; /** Overrides the phone's setting. */ scheme?: "light" | "dark"; children: React.ReactNode }) {
  const phone = useColorScheme();
  const isDark = (scheme ?? phone) === "dark";
  const theme = useMemo(() => themeOf(isDark, accent), [isDark, accent]);
  return <ThemeContext.Provider value={theme}>{children}</ThemeContext.Provider>;
}

export function useTheme(): Theme {
  const theme = useContext(ThemeContext);
  if (!theme) throw new Error("useTheme needs a ThemeProvider above it");
  return theme;
}
