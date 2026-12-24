"use client";

import { useState } from "react";
import { Button } from "@marunthagam/ui";
import { comboFromEvent, conflictFor, defaultKeys, type ShortcutSpec } from "@/config/shortcuts";
import { problemMessage } from "@/lib/problem";
import { useResetShortcut, useSetShortcut } from "../queries";

/**
 * Change one shortcut (MKT-08): press Change, then the keys you want. A key that is taken, or that the browser keeps,
 * says so and nothing is saved; Esc cancels. Reset puts the document's keys back.
 */
export function ShortcutKeyEditor({ shortcut }: { shortcut: ShortcutSpec }) {
  const set = useSetShortcut();
  const reset = useResetShortcut();
  const [listening, setListening] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const changed = shortcut.keys !== defaultKeys(shortcut.id);

  const onKeyDown = (e: React.KeyboardEvent<HTMLButtonElement>) => {
    if (!listening) return;
    e.preventDefault();
    e.stopPropagation();
    if (e.key === "Escape") {
      setListening(false);
      setMessage(null);
      return;
    }
    const combo = comboFromEvent(e.nativeEvent);
    if (!combo) return setMessage("Press a function key, or Ctrl or Alt with a key.");
    const problem = conflictFor(shortcut.id, combo);
    if (problem) return setMessage(problem);
    setMessage(null);
    set.mutate(
      { id: shortcut.id, keys: combo },
      { onSuccess: () => setListening(false), onError: (err) => setMessage(problemMessage(err, "Couldn't save the keys.")) },
    );
  };

  return (
    <span className="flex flex-col items-end gap-1">
      <span className="flex items-center gap-1">
        <Button
          variant="outline"
          size="sm"
          onClick={() => {
            setListening(true);
            setMessage(null);
          }}
          onKeyDown={onKeyDown}
          onBlur={() => setListening(false)}
          aria-label={`Change the keys for ${shortcut.action}`}
          data-testid="shortcut-change"
        >
          {listening ? "Press the keys…" : "Change"}
        </Button>
        {changed && (
          <Button variant="ghost" size="sm" loading={reset.isPending} onClick={() => reset.mutate(shortcut.id)} aria-label={`Reset ${shortcut.action} to ${defaultKeys(shortcut.id)}`} data-testid="shortcut-reset">
            Reset
          </Button>
        )}
      </span>
      {message && (
        <span role="alert" className="max-w-[260px] text-right text-[12px] text-critical" data-testid="shortcut-message">
          {message}
        </span>
      )}
    </span>
  );
}
