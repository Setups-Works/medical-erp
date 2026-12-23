import { Kbd } from "@meno/ui";

const HINTS = [
  ["F2", "Search"],
  ["F3", "Customer"],
  ["Alt N", "New customer"],
  ["Alt R", "Repeat last bill"],
  ["F4", "Prescription"],
  ["F6", "Hold"],
  ["F7", "Recall"],
  ["F8", "Bill discount"],
  ["F9", "Payment"],
  ["F10", "Save & print"],
  ["Ctrl Del", "Remove line"],
  ["Ctrl L", "Loose"],
  ["↑ ↓ ← →", "Move in lines"],
  ["Alt ↑↓", "Change batch"],
  ["Enter", "Back to search"],
] as const;

/** The counter's keys (docs/design/POS_KEYBOARD.md). Hidden on narrow screens, which have no F-keys. */
export function PosKeyHints() {
  return (
    <ul className="hidden flex-wrap gap-x-3.5 gap-y-1 border-t border-line px-5 py-2 text-[12px] text-ink-3 lg:flex" aria-label="Keyboard shortcuts" data-testid="pos-keys">
      {HINTS.map(([key, label]) => (
        <li key={key} className="inline-flex items-center gap-1.5"><Kbd>{key}</Kbd>{label}</li>
      ))}
    </ul>
  );
}
