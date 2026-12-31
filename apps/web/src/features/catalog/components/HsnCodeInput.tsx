"use client";

import { forwardRef } from "react";
import { SuggestInput, type SuggestInputProps } from "@marunthagam/ui";
import { useHsnCodes } from "../addQueries";

/**
 * HSN code with a dropdown of common pharmacy codes and the business's own, each with its name and GST today. Search by
 * number or by name ("bandage"); any other code can still be typed, and the list failing to load leaves a plain box.
 */
export const HsnCodeInput = forwardRef<HTMLInputElement, Omit<SuggestInputProps, "suggestions" | "describe">>(function HsnCodeInput(props, ref) {
  const choices = useHsnCodes().data?.items ?? [];
  const describe = (code: string) => {
    const c = choices.find((x) => x.code === code);
    return c && [c.description, c.rate && `GST ${c.rate}%`].filter(Boolean).join(" · ");
  };
  return <SuggestInput ref={ref} {...props} className="font-mono" maxLength={8} suggestions={choices.map((c) => c.code ?? "")} describe={describe} />;
});
