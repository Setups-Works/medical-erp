import { Fragment, useEffect } from "react";
import { rememberLanguage, speak, useLanguageCode, useMyLanguage } from "./language";

/** Draws the app in the person's language. Changing it draws everything again, so nothing is left half in the old one. */
export function LanguageGate({ children }: { children: React.ReactNode }) {
  const code = useLanguageCode();
  const answered = useMyLanguage().data?.data.language;
  useEffect(() => {
    if (answered) rememberLanguage(answered);
  }, [answered]);
  // Before the children are drawn, so here and not in an effect.
  speak(code);
  return <Fragment key={code}>{children}</Fragment>;
}
