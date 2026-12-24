"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { Button, Dialog, DialogContent, Icon, Input, Kbd } from "@marunthagam/ui";
import { useNavItems } from "@/features/edition/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { commandPaletteStore, useCommandPalette } from "@/stores/commandPalette";
import { useRecordSearch } from "../queries";
import { KIND_ORDER, MIN_QUERY, matchPages, step, type SearchHit } from "../utils";

/**
 * Command search (NAV-02, Ctrl+K): type to jump to any menu item you may open, a medicine, a customer, a supplier or a
 * bill number. Arrow keys move, Enter opens, Esc closes. The menu part answers at once; the record part asks the API after
 * two letters. Focus returns to where it was when the box closes.
 */
export function CommandPalette() {
  const open = useCommandPalette();
  return (
    <Dialog open={open} onOpenChange={commandPaletteStore.set}>
      {open && <PaletteBody />}
    </Dialog>
  );
}

function PaletteBody() {
  const router = useRouter();
  const permissions = usePermissions();
  const items = useNavItems();
  const [query, setQuery] = useState("");
  const [active, setActive] = useState(0);
  const list = useRef<HTMLUListElement>(null);
  const records = useRecordSearch(query, permissions.has);
  const pages = useMemo(() => matchPages(items, permissions.has, query), [items, permissions, query]);
  const hits: SearchHit[] = useMemo(() => {
    const all = [...pages, ...(query.trim().length >= MIN_QUERY ? (records.data ?? []) : [])];
    return KIND_ORDER.flatMap((k) => all.filter((h) => h.kind === k.kind));
  }, [pages, records.data, query]);

  useEffect(() => setActive(0), [query]);
  useEffect(() => {
    list.current?.querySelector(`[data-index="${active}"]`)?.scrollIntoView({ block: "nearest" });
  }, [active]);

  const go = (hit: SearchHit | undefined) => {
    if (!hit) return;
    commandPaletteStore.close();
    router.push(hit.href);
  };

  const onKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === "ArrowDown" || e.key === "ArrowUp") {
      e.preventDefault();
      setActive((i) => step(i, hits.length, e.key === "ArrowDown" ? 1 : -1));
    } else if (e.key === "Enter") {
      e.preventDefault();
      go(hits[active]);
    }
  };

  let index = -1;
  return (
    <DialogContent title="Command search" description="Jump to a screen, medicine, customer, supplier or bill." className="sm:max-w-[560px]" data-testid="command-palette" onOpenAutoFocus={(e) => e.preventDefault()}>
      <div className="flex flex-col gap-3">
        <Input
          autoFocus
          role="combobox"
          aria-expanded
          aria-controls="command-results"
          aria-activedescendant={hits[active] ? `command-hit-${active}` : undefined}
          aria-label="Search"
          placeholder="Search screens, medicines, customers, suppliers, bill numbers"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          onKeyDown={onKeyDown}
          data-testid="command-input"
        />
        <ul id="command-results" role="listbox" ref={list} className="-mx-1 flex max-h-[50dvh] flex-col overflow-y-auto" data-testid="command-results">
          {KIND_ORDER.map(({ kind, title }) => {
            const rows = hits.filter((h) => h.kind === kind);
            if (!rows.length) return null;
            return (
              <li key={kind} role="presentation">
                <p className="px-2 pt-2 pb-1 text-[11.5px] font-medium tracking-wide text-ink-4 uppercase">{title}</p>
                <ul role="presentation">
                  {rows.map((h) => {
                    index += 1;
                    const i = index;
                    return (
                      <li key={h.key} role="option" id={`command-hit-${i}`} data-index={i} aria-selected={i === active}>
                        <Button variant="ghost" tabIndex={-1} onMouseMove={() => setActive(i)} onClick={() => go(h)} className={`h-auto min-h-9 w-full justify-start gap-2 px-2 py-1.5 text-left text-[13.5px] font-normal ${i === active ? "bg-hover text-ink" : "text-ink-2"}`}>
                          <span className="min-w-0 flex-1 truncate">{h.label}</span>
                          {h.hint && <span className="hidden max-w-[45%] truncate text-[12px] text-ink-4 sm:block">{h.hint}</span>}
                          <Icon name="arrow-right" className="text-ink-4" />
                        </Button>
                      </li>
                    );
                  })}
                </ul>
              </li>
            );
          })}
        </ul>
        {!hits.length && (
          <p className="px-1 text-[13.5px] text-ink-3" data-testid="command-empty">
            {query.trim().length < MIN_QUERY ? "Type at least two letters to search medicines, customers, suppliers and bills." : records.isFetching ? "Searching…" : "Nothing matches that."}
          </p>
        )}
        <p className="flex flex-wrap items-center gap-2 text-[12px] text-ink-4">
          <Kbd>↑</Kbd>
          <Kbd>↓</Kbd> move <Kbd>Enter</Kbd> open <Kbd>Esc</Kbd> close
          {records.isFetching && <span aria-live="polite">Searching…</span>}
        </p>
      </div>
    </DialogContent>
  );
}
