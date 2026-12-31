import { Button } from "@marunthagam/ui";

/** The row action: "End date" while the row is open, "Change end date" once it has one. `label` names the row for screen readers. */
export function EndDateButton({ validTo, label, onClick }: { validTo: string | undefined; label: string; onClick: () => void }) {
  return (
    <Button variant="ghost" size="sm" onClick={onClick} aria-label={label}>
      {validTo ? "Change end date" : "End date"}
    </Button>
  );
}
