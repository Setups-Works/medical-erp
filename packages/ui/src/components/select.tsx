"use client";

import * as P from "@radix-ui/react-popover";
import { Check, ChevronDown, Search } from "lucide-react";
import { forwardRef, useEffect, useId, useRef, useState } from "react";
import { cn } from "../cn";
import { useFieldControl } from "./field";
import { controlClass } from "./input";
import { matchOptions, stepOption } from "./selectSearch";

export type SelectOption = { value: string; label: string; description?: string; disabled?: boolean; /** Shown after the label in a Segmented filter. */ count?: number };

type SelectProps = {
  value: string | undefined;
  onValueChange: (value: string) => void;
  /** Options always come from the API (no hard-coded lists, rule 13). */
  options: readonly SelectOption[];
  placeholder?: string;
  disabled?: boolean;
  id?: string;
  name?: string;
  className?: string;
  "aria-invalid"?: boolean;
  "aria-describedby"?: string;
  "aria-required"?: boolean;
  /** Name for a select that has no visible label (for example one inside a list row). */
  "aria-label"?: string;
};

/**
 * Dropdown with a search bar on top (never a native <select>, DESIGN_LANGUAGE §4). Enter, Space, ↑ or ↓ open it and a letter
 * opens it searching for that letter. Inside: type to narrow, ↑ ↓ Home End move, Enter picks, Esc or Tab closes.
 */
export const Select = forwardRef<HTMLButtonElement, SelectProps>(function Select(props, ref) {
  const { value, onValueChange, options, placeholder = "Select…", disabled, id, name, className, ...aria } = useFieldControl(props);
  const listId = useId();
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState("");
  const [at, setAt] = useState(-1);
  const trigger = useRef<HTMLButtonElement | null>(null);
  const search = useRef<HTMLInputElement>(null);
  const list = useRef<HTMLUListElement>(null);
  const chosen = options.find((o) => o.value === value);
  const shown = matchOptions(options, query);

  const show = (typed = "") => {
    if (disabled) return;
    setQuery(typed);
    setAt(typed ? stepOption(matchOptions(options, typed), -1, 1) : options.findIndex((o) => o.value === value));
    setOpen(true);
  };
  const pick = (o: SelectOption) => {
    if (o.disabled) return;
    setOpen(false);
    if (o.value !== value) onValueChange(o.value);
  };
  useEffect(() => {
    if (open) list.current?.querySelector("[data-highlighted]")?.scrollIntoView({ block: "nearest" });
  }, [open, at, query]);

  return (
    <P.Root open={open} onOpenChange={(next) => (next ? show() : setOpen(false))}>
      <P.Trigger asChild>
        <button
          ref={(node) => {
            trigger.current = node;
            if (typeof ref === "function") ref(node);
            else if (ref) ref.current = node;
          }}
          type="button"
          role="combobox"
          id={id}
          disabled={disabled}
          {...aria}
          aria-haspopup="listbox"
          aria-expanded={open}
          aria-controls={listId}
          data-placeholder={chosen ? undefined : ""}
          onKeyDown={(e) => {
            if (e.ctrlKey || e.metaKey || e.altKey || open) return;
            const letter = e.key.length === 1 && e.key !== " ";
            if (!letter && !["Enter", " ", "ArrowDown", "ArrowUp"].includes(e.key)) return;
            e.preventDefault();
            show(letter ? e.key : "");
          }}
          className={cn(
            controlClass,
            // Browsers match :read-only on every button, so undo controlClass's read-only grey; disabled still greys.
            "flex h-9 items-center justify-between gap-2 px-3 text-left text-[14px] read-only:bg-raised disabled:bg-sunken pointer-coarse:h-10 data-[placeholder]:text-ink-4",
            className,
          )}
        >
          <span className="min-w-0 flex-1 truncate" title={chosen?.label}>
            {chosen?.label ?? placeholder}
          </span>
          <ChevronDown className="size-4 shrink-0 text-ink-3" aria-hidden />
        </button>
      </P.Trigger>
      {name && <input type="hidden" name={name} value={value ?? ""} disabled={disabled} />}
      <P.Portal>
        <P.Content
          align="start"
          sideOffset={6}
          data-select-list=""
          className="z-50 flex max-h-[min(360px,var(--radix-popover-content-available-height))] w-max min-w-[max(var(--radix-popover-trigger-width),180px)] max-w-[var(--radix-popover-content-available-width)] flex-col overflow-hidden rounded-tile bg-raised shadow-pop outline-none"
          onOpenAutoFocus={(e) => {
            e.preventDefault();
            // Keeps its height while typing shortens the list: one drawn above the box would jump below it.
            const box = list.current?.parentElement;
            if (box && !query) box.style.minHeight = `${box.offsetHeight}px`;
            // On a phone the keyboard would cover the list: it opens when the search bar is touched.
            (window.matchMedia("(pointer: coarse)").matches ? list : search).current?.focus();
          }}
          // A dialog behind blocks scrolling outside itself, and this list is drawn outside it.
          onWheel={(e) => e.stopPropagation()}
          onTouchMove={(e) => e.stopPropagation()}
          onKeyDown={(e) => {
            // The keys are the list's own while it is open: a grid or form around it must not act on them too.
            e.stopPropagation();
            if (e.nativeEvent.isComposing) return;
            const move = (to: number) => {
              e.preventDefault();
              if (to >= 0) setAt(to);
            };
            if (e.key === "ArrowDown") move(stepOption(shown, at, 1));
            else if (e.key === "ArrowUp") move(stepOption(shown, at, -1));
            else if (e.key === "Home" && !query) move(stepOption(shown, -1, 1));
            else if (e.key === "End" && !query) move(stepOption(shown, 0, -1));
            else if (e.key === "Enter") {
              e.preventDefault();
              const o = shown[at];
              if (o) pick(o);
            } else if (e.key === "Tab") {
              // From the button, so Tab goes on to the field after it.
              trigger.current?.focus();
              setOpen(false);
            }
          }}
        >
          <div className="relative flex shrink-0 items-center border-b border-line">
            <Search className="pointer-events-none absolute left-3 size-4 text-ink-3" aria-hidden />
            <input
              ref={search}
              type="search"
              value={query}
              onChange={(e) => {
                setQuery(e.target.value);
                setAt(stepOption(matchOptions(options, e.target.value), -1, 1));
              }}
              placeholder="Search"
              aria-label="Search this list"
              aria-controls={listId}
              aria-activedescendant={shown[at] ? `${listId}-${at}` : undefined}
              autoComplete="off"
              className="h-9 w-full min-w-0 bg-transparent pr-3 pl-9 text-[13.5px] text-ink outline-none placeholder:text-ink-4 pointer-coarse:h-10 [&::-webkit-search-cancel-button]:hidden"
            />
          </div>
          <ul ref={list} id={listId} role="listbox" tabIndex={-1} aria-label={aria["aria-label"]} className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-1 outline-none">
            {shown.length === 0 && <li className="px-2.5 py-1.5 text-[13.5px] text-ink-3">Nothing matches.</li>}
            {shown.map((o, i) => (
              <li
                key={o.value}
                id={`${listId}-${i}`}
                role="option"
                aria-selected={o.value === value}
                aria-disabled={o.disabled || undefined}
                data-highlighted={i === at ? "" : undefined}
                onPointerMove={() => !o.disabled && i !== at && setAt(i)}
                onClick={() => pick(o)}
                className={cn("relative flex cursor-default items-center rounded-tab py-1.5 pr-8 pl-2.5 text-[13.5px] text-ink select-none data-[highlighted]:bg-hover pointer-coarse:py-2.5", o.disabled && "opacity-50")}
              >
                {o.label}
                {o.value === value && <Check className="absolute right-2 size-3.5" aria-hidden />}
              </li>
            ))}
          </ul>
        </P.Content>
      </P.Portal>
    </P.Root>
  );
});
