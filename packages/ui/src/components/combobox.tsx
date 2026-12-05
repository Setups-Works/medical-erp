"use client";

import { forwardRef, useId, useState } from "react";
import { cn } from "../cn";
import { useFieldControl } from "./field";
import { controlClass } from "./input";
import type { SelectOption } from "./select";

type ComboboxProps = {
  value: string | undefined;
  onValueChange: (value: string) => void;
  /** Options always come from the API (rule 13). Only a listed value can be chosen; use SuggestInput for free text. */
  options: readonly SelectOption[];
  placeholder?: string;
  /** Shown when the typed text matches nothing. */
  emptyText?: string;
  disabled?: boolean;
  id?: string;
  name?: string;
  className?: string;
  "aria-invalid"?: boolean;
  "aria-describedby"?: string;
  "aria-required"?: boolean;
};

/**
 * Search-and-pick for a long list (manufacturers, parties, items) where the answer must be one of the options. Type to
 * filter, ↑/↓ move, Enter picks, Esc closes; leaving the box puts the chosen label back. ARIA 1.2 combobox with a listbox.
 */
export const Combobox = forwardRef<HTMLInputElement, ComboboxProps>(function Combobox(props, ref) {
  const { value, onValueChange, options, placeholder = "Search…", emptyText = "Nothing matches.", disabled, id, name, className, ...aria } = useFieldControl(props);
  const listId = useId();
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState<string | null>(null);
  const [active, setActive] = useState(0);
  const chosen = options.find((o) => o.value === value);
  const text = query ?? chosen?.label ?? "";
  const needle = (query ?? "").trim().toLowerCase();
  const shown = needle ? options.filter((o) => o.label.toLowerCase().includes(needle)) : options;

  const pick = (o: SelectOption) => {
    if (o.disabled) return;
    onValueChange(o.value);
    setQuery(null);
    setOpen(false);
  };

  return (
    <div className="relative">
      <input
        ref={ref}
        id={id}
        name={name}
        type="text"
        role="combobox"
        aria-autocomplete="list"
        aria-expanded={open}
        aria-controls={listId}
        aria-activedescendant={open && shown[active] ? `${listId}-${active}` : undefined}
        autoComplete="off"
        disabled={disabled}
        placeholder={placeholder}
        value={text}
        {...aria}
        className={cn(controlClass, "h-9 px-3 text-[14px] pointer-coarse:h-10", className)}
        onChange={(e) => {
          setQuery(e.target.value);
          setActive(0);
          setOpen(true);
        }}
        onFocus={(e) => {
          e.currentTarget.select();
          setOpen(true);
        }}
        onBlur={() => {
          setOpen(false);
          setQuery(null);
        }}
        onKeyDown={(e) => {
          if (e.key === "ArrowDown" || e.key === "ArrowUp") {
            e.preventDefault();
            if (!open) return setOpen(true);
            if (shown.length) setActive((i) => (i + (e.key === "ArrowDown" ? 1 : -1) + shown.length) % shown.length);
          } else if (e.key === "Enter" && open) {
            const o = shown[active];
            if (o) {
              e.preventDefault();
              pick(o);
            }
          } else if (e.key === "Escape" && open) {
            e.preventDefault();
            e.stopPropagation();
            setOpen(false);
            setQuery(null);
          }
        }}
      />
      <ul id={listId} role="listbox" hidden={!open} className="absolute top-full right-0 left-0 z-30 mt-1 max-h-56 overflow-y-auto rounded-tile bg-raised p-1 shadow-pop">
        {shown.length === 0 && <li className="px-2.5 py-1.5 text-[13.5px] text-ink-3">{emptyText}</li>}
        {shown.map((o, i) => (
          <li
            key={o.value}
            id={`${listId}-${i}`}
            role="option"
            aria-selected={o.value === value}
            aria-disabled={o.disabled || undefined}
            // mousedown, not click: picking must happen before the input's blur closes the list.
            onMouseDown={(e) => {
              e.preventDefault();
              pick(o);
            }}
            className={cn("cursor-default truncate rounded-tab px-2.5 py-1.5 text-[13.5px] text-ink-2 hover:bg-hover", i === active && "bg-hover text-ink", o.value === value && "font-medium text-ink", o.disabled && "opacity-45")}
          >
            {o.label}
            {o.description && <span className="ml-2 text-[12px] text-ink-3">{o.description}</span>}
          </li>
        ))}
      </ul>
    </div>
  );
});
