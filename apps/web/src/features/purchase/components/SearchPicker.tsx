"use client";

import { forwardRef, useRef, useState, type ComponentProps } from "react";
import { Field, Icon, Input, Popover, PopoverAnchor, PopoverContent, Skeleton, cn } from "@marunthagam/ui";
import { SetupFix, type SetupNeed } from "@/components/SetupFix";
import { MIN_SEARCH } from "@/features/catalog/utils";
import type { Browse } from "@/hooks/usePickList";

export type Hit = { id: string; title: string; code?: string; detail?: string; /** Why it can't be added (shown under it, dimmed). Picking it still calls onPick so the screen can explain. */ blocked?: string };

type Props = {
  label: string;
  hint?: string;
  placeholder: string;
  testId: string;
  /** What is typed in the box. The screen owns it, debounces it and runs the search. */
  text: string;
  onTextChange: (text: string) => void;
  /** undefined until the first answer; only shown when a search term is active. */
  hits: Hit[] | undefined;
  searching: boolean;
  /** True when the typed text is long enough to have been searched. Not needed with `browse`. */
  active?: boolean;
  /** A dropdown that lists everyone as soon as the box has the cursor, and more on scrolling (`usePickList`). */
  browse?: Browse;
  error?: string | null;
  emptyText: string;
  /** What to offer to add when nothing matches. */
  emptyAdd?: SetupNeed;
  onPick: (id: string) => void;
  disabled?: boolean;
  required?: boolean;
  fieldError?: string;
  inputRef?: React.Ref<HTMLInputElement>;
  /** Show the results as a dropdown over the page while the picker has focus, instead of pushing the page down. */
  floating?: boolean;
};

/** The box of a dropdown, with the search icon in it. Field gives it the id and the error as it does a plain input. */
const SearchBox = forwardRef<HTMLInputElement, ComponentProps<typeof Input>>(function SearchBox(props, ref) {
  return (
    <div className="relative flex items-center">
      <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
      <Input ref={ref} {...props} className="pl-9" />
    </div>
  );
});

/**
 * Search-and-pick against an API search (suppliers, medicines): type 2+ letters, ↓ moves into the results, ↑ ↓ move between
 * them, Enter picks (Enter in the box picks the first result), ↑ on the first result returns to the box, Esc
 * clears. A result that can't be added says why when it is picked. The screen decides what picking means.
 * With `browse` the whole list drops down first and typing narrows it; Esc closes it. Enter in an empty box never picks.
 */
export function SearchPicker({ label, hint, placeholder, testId, text, onTextChange, hits, searching, active = false, browse, error, emptyText, emptyAdd, onPick, disabled, required, fieldError, inputRef, floating }: Props) {
  const list = useRef<HTMLUListElement>(null);
  const input = useRef<HTMLInputElement | null>(null);
  const [focused, setFocused] = useState(false);
  const [open, setOpen] = useState(false);
  const panel = useRef<HTMLDivElement>(null);
  const tooShort = !browse && text.trim().length > 0 && text.trim().length < MIN_SEARCH;
  const buttons = () => Array.from(list.current?.querySelectorAll<HTMLButtonElement>("button:not(:disabled)") ?? []);
  const typed = text.trim().toLowerCase();
  const top = hits?.[0];
  // Nothing typed, an answer still on its way, or one letter that fits nobody: Enter must not choose someone for them.
  const first = browse ? (typed && browse.settled && (typed.length >= MIN_SEARCH || top?.title.toLowerCase().startsWith(typed)) ? top : undefined) : active ? top : undefined;
  const nobody = Boolean(browse?.settled && hits?.length === 0);
  const pick = (id: string) => {
    setOpen(false);
    onPick(id);
  };
  const moreNear = (el: HTMLElement) => el.scrollHeight - el.scrollTop - el.clientHeight < 160 && browse?.loadMore?.();
  const setRef = (node: HTMLInputElement | null) => {
    input.current = node;
    if (typeof inputRef === "function") inputRef(node);
    else if (inputRef) (inputRef as React.MutableRefObject<HTMLInputElement | null>).current = node;
  };

  const results =
    (active || browse) &&
        (error ? (
          <p role="alert" className="text-[12.5px] text-critical">
            {error}
          </p>
        ) : hits === undefined ? (
          <Skeleton className="h-12" />
        ) : hits.length === 0 ? (
          <div className="flex flex-wrap items-center gap-x-3 gap-y-2 text-[13px] text-ink-3">
            <p>{emptyText}</p>
            {emptyAdd && <SetupFix need={emptyAdd} />}
          </div>
        ) : (
          <ul
            ref={list}
            aria-label={`${label}: matches`}
            className={cn("flex max-h-72 flex-col divide-y divide-line overflow-y-auto overscroll-contain", !browse && "rounded-tile shadow-[inset_0_0_0_1px_var(--line)]", searching && !browse?.loadingMore && "opacity-70")}
            data-testid={`${testId}-results`}
            onScroll={(e) => moreNear(e.currentTarget)}
            onKeyDown={(e) => {
              if (browse && e.key === "Escape") {
                e.preventDefault();
                e.stopPropagation();
                input.current?.focus();
                setOpen(false);
                return;
              }
              if (e.key !== "ArrowDown" && e.key !== "ArrowUp") return;
              e.preventDefault();
              const all = buttons();
              const at = all.indexOf(document.activeElement as HTMLButtonElement);
              if (e.key === "ArrowDown") all[Math.min(all.length - 1, at + 1)]?.focus();
              else if (at <= 0) input.current?.focus();
              else all[at - 1]?.focus();
            }}
          >
            {hits.map((h) => (
              <li key={h.id}>
                <button
                  type="button"
                  onClick={() => pick(h.id)}
                  className={cn("flex min-h-10 w-full flex-col gap-0.5 px-4 py-2 text-left hover:bg-hover focus-visible:bg-hover focus-visible:outline-none", h.blocked && "opacity-60")}
                >
                  <span className="text-[13.5px] font-medium text-ink">
                    {h.title} {h.code && <span className="font-mono text-[12px] font-normal text-ink-4">{h.code}</span>}
                  </span>
                  {h.detail && <span className="text-[12.5px] text-ink-3">{h.detail}</span>}
                  {h.blocked && <span className="text-[12px] text-ink-3">{h.blocked}</span>}
                </button>
              </li>
            ))}
            {browse?.loadingMore && <li className="px-4 py-2 text-[12.5px] text-ink-3">Loading more…</li>}
          </ul>
        ));

  const Box = browse ? SearchBox : Input;
  const field = (
    <Box
      ref={setRef}
      type="search"
      value={text}
      onChange={(e) => {
        onTextChange(e.target.value);
        setOpen(true);
      }}
      onFocus={() => setOpen(true)}
      onClick={() => setOpen(true)}
      placeholder={placeholder}
      autoComplete="off"
      disabled={disabled}
      data-testid={`${testId}-search`}
      onKeyDown={(e) => {
        if (e.key === "ArrowDown") {
          e.preventDefault();
          if (browse && !open) setOpen(true);
          else buttons()[0]?.focus();
        } else if (e.key === "Enter") {
          e.preventDefault();
          if (first) pick(first.id);
          else setOpen(true);
        } else if (e.key === "Escape" && browse && open && !nobody) {
          e.preventDefault();
          e.stopPropagation();
          setOpen(false);
        } else if (e.key === "Escape" && text) {
          e.preventDefault();
          e.stopPropagation();
          onTextChange("");
        }
      }}
    />
  );

  return (
    <div
      className={cn("flex flex-col gap-2", floating && "relative")}
      data-testid={testId}
      onFocus={() => setFocused(true)}
      onBlur={(e) => {
        const to = e.relatedTarget;
        if (e.currentTarget.contains(to) || panel.current?.contains(to)) return;
        setFocused(false);
        setOpen(false);
      }}
    >
      {browse ? (
        <Popover open={open && !nobody && !disabled}>
          <PopoverAnchor asChild>
            <div>
              <Field label={label} hint={hint} error={fieldError} required={required}>
                {field}
              </Field>
            </div>
          </PopoverAnchor>
          <PopoverContent
            ref={panel}
            align="start"
            sideOffset={4}
            className="w-(--radix-popover-trigger-width) overflow-hidden p-0"
            // The cursor stays in the box; this component closes the list itself.
            onOpenAutoFocus={(e) => e.preventDefault()}
            onCloseAutoFocus={(e) => e.preventDefault()}
            onEscapeKeyDown={(e) => e.preventDefault()}
            onMouseDown={(e) => e.preventDefault()}
            // A dialog behind blocks scrolling outside itself, and this list is drawn outside it.
            onWheel={(e) => e.stopPropagation()}
            onTouchMove={(e) => e.stopPropagation()}
          >
            {error || hits === undefined ? <div className="p-3">{results}</div> : results}
          </PopoverContent>
        </Popover>
      ) : (
        <Field label={label} hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : hint} error={fieldError} required={required}>
          {field}
        </Field>
      )}
      {/* Nobody to list: said in the page, where the button that adds one stays put when the box loses the cursor. */}
      {browse ? (
        nobody && (typed || focused) && results
      ) : floating ? (
        results && focused && (
          // Keeps focus in the box while a result is clicked, so the list is still there on mouse up.
          <div onMouseDown={(e) => e.preventDefault()} className="absolute inset-x-0 top-full z-20 mt-1 rounded-tile bg-raised p-2 shadow-pop">
            {results}
          </div>
        )
      ) : (
        results
      )}
    </div>
  );
}
