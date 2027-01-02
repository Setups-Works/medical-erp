import { Appearance } from "react-native";
import { themeStore } from "@/api/secureStore";
import { remembered } from "@/api/remembered";

/** `auto` follows the phone's own setting. */
export type ThemeChoice = "auto" | "light" | "dark";
export const THEMES: readonly { value: ThemeChoice; label: string }[] = [
  { value: "auto", label: "Same as the phone" },
  { value: "light", label: "Light" },
  { value: "dark", label: "Dark" },
];

const store = remembered<ThemeChoice>(themeStore, "auto", (saved) => THEMES.find((t) => t.value === saved)?.value ?? "auto");

/** The phone is told, so its keyboard, its own dialogs and the line with the clock follow too, and `useColorScheme` gives the choice. */
const apply = () => Appearance.setColorScheme(store.get());

export async function openTheme() {
  await store.open();
  if (store.get() !== "auto") apply();
}
export function chooseTheme(next: ThemeChoice) {
  store.set(next);
  apply();
}
export const useThemeChoice = store.use;
