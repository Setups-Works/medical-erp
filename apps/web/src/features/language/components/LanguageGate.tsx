"use client";

import { Fragment, useEffect, useState } from "react";
import { activateLanguage, resetLanguage } from "../dictionary";
import { useLanguageCode } from "../queries";

/** Draws the signed-in app in the person's language (PLT-18). Changing it draws everything again, so nothing is left half in the old one. */
export function LanguageGate({ children }: { children: React.ReactNode }) {
  const code = useLanguageCode();
  const [shown, setShown] = useState<string | null>(null);
  useEffect(() => {
    let current = true;
    void activateLanguage(code).then(() => current && setShown(code.toLowerCase()));
    return () => {
      current = false;
    };
  }, [code]);
  // The sign-in pages are in English, and the next person may read another language.
  useEffect(() => resetLanguage, []);
  return shown === null ? null : <Fragment key={shown}>{children}</Fragment>;
}
