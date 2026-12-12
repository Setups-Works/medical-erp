"use client";

import { forwardRef, useRef } from "react";
import { cleanCode, isScan } from "../scan";
import { Input, type InputProps } from "./input";

export type BarcodeInputProps = Omit<InputProps, "value" | "onSubmit" | "defaultValue"> & {
  /** A barcode scan arrived (fast keystrokes ending in Enter). The box is cleared, ready for the next scan. */
  onScan: (code: string) => void;
  /** The person typed something and pressed Enter (not a scan): search for it. The box keeps its text. */
  onSubmitText?: (text: string) => void;
  maxGapMs?: number;
  minLength?: number;
};

/**
 * Barcode-first text box for POS and purchase. A scanner acts as a keyboard that types the code very fast and presses
 * Enter: that calls {@code onScan} and clears the box. Typing and pressing Enter calls {@code onSubmitText} instead, so
 * the same box serves both. Pasting never counts as a scan. Uncontrolled: the screen doesn't need the typed text.
 */
export const BarcodeInput = forwardRef<HTMLInputElement, BarcodeInputProps>(function BarcodeInput(
  { onScan, onSubmitText, maxGapMs, minLength, onKeyDown, onChange, ...rest },
  ref,
) {
  // Key times of the text now in the box; a deleted or pasted character makes the run "not a scan".
  const times = useRef<number[]>([]);
  const dirty = useRef(false);

  return (
    <Input
      ref={ref}
      type="text"
      inputMode="text"
      autoComplete="off"
      autoCapitalize="off"
      spellCheck={false}
      onChange={(e) => {
        if (e.currentTarget.value === "") {
          times.current = [];
          dirty.current = false;
        }
        onChange?.(e);
      }}
      onKeyDown={(e) => {
        onKeyDown?.(e);
        if (e.defaultPrevented) return;
        const input = e.currentTarget;
        if (e.key === "Enter") {
          const code = cleanCode(input.value);
          if (!code) return;
          e.preventDefault();
          const scanned = !dirty.current && isScan(times.current, { maxGapMs, minLength }) && times.current.length === code.length;
          times.current = [];
          dirty.current = false;
          if (scanned) {
            input.value = "";
            onScan(code);
          } else {
            onSubmitText?.(code);
          }
          return;
        }
        if (e.key.length === 1 && !e.ctrlKey && !e.metaKey && !e.altKey) {
          times.current.push(e.timeStamp);
        } else if (e.key === "Backspace" || e.key === "Delete" || ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "v")) {
          dirty.current = true;
        }
      }}
      {...rest}
    />
  );
});
