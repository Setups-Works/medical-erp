import { Geist_400Regular } from "@expo-google-fonts/geist/400Regular";
import { Geist_500Medium } from "@expo-google-fonts/geist/500Medium";
import { Geist_600SemiBold } from "@expo-google-fonts/geist/600SemiBold";
import { GeistMono_400Regular } from "@expo-google-fonts/geist-mono/400Regular";
import { GeistMono_600SemiBold } from "@expo-google-fonts/geist-mono/600SemiBold";
import { InstrumentSerif_400Regular } from "@expo-google-fonts/instrument-serif/400Regular";

/** Loaded once in app/_layout.tsx. */
export const fontFiles = { Geist_400Regular, Geist_500Medium, Geist_600SemiBold, GeistMono_400Regular, GeistMono_600SemiBold, InstrumentSerif_400Regular };

/** One family per weight: with a custom font, Android ignores or fakes `fontWeight`. */
export const fonts = {
  regular: "Geist_400Regular",
  medium: "Geist_500Medium",
  semibold: "Geist_600SemiBold",
  mono: "GeistMono_400Regular",
  monoSemibold: "GeistMono_600SemiBold",
  /** The Marunthagam wordmark only. */
  brand: "InstrumentSerif_400Regular",
} as const satisfies Record<string, keyof typeof fontFiles>;
