"use client";

import { Badge, Button, Dialog, DialogContent, Icon } from "@marunthagam/ui";
import { useActiveBranch } from "@/features/branches/useActiveBranch";
import { ALL_BRANCHES, setActiveBranch, useStoredBranch } from "@/stores/activeBranch";
import { setBranchPickerOpen, useBranchPickerOpen } from "@/stores/branchPicker";

/**
 * Asks which branch to work in after sign-in, only when there is more than one. Opens again from "Switch branch" in the
 * account menu. Closing it without choosing means all branches.
 */
export function BranchPicker() {
  const { items, branch } = useActiveBranch();
  const stored = useStoredBranch();
  const asked = useBranchPickerOpen();
  // Nothing usable stored: first sign-in on this computer, or another business's choice.
  const unchosen = stored !== ALL_BRANCHES && !branch;
  const open = items.length > 1 && (asked || unchosen);
  const choose = (id: string) => {
    setActiveBranch(id);
    setBranchPickerOpen(false);
  };
  return (
    <Dialog open={open} onOpenChange={(next) => !next && choose(branch?.id ?? ALL_BRANCHES)}>
      <DialogContent title="Choose your branch" data-testid="branch-picker">
        {/* The padding keeps the keyboard focus outline inside the scroll box, which would otherwise cut it off. */}
        <ul className="-m-1 flex max-h-[60vh] flex-col gap-2 overflow-y-auto p-1">
          {items.map((b) => (
            <BranchCard key={b.id} selected={stored === b.id} onClick={() => choose(b.id ?? "")}>
              <span className="flex items-center gap-2">
                <span className="min-w-0 truncate text-[13.5px] font-medium text-ink">{b.name}</span>
                {b.headOffice && <Badge>Head office</Badge>}
              </span>
              <span className="truncate text-[12.5px] text-ink-3">{[b.code, b.city].filter(Boolean).join(" · ")}</span>
              <span className="text-[12.5px] text-ink-2">{b.firmGstin ? <>GSTIN <span className="font-mono">{b.firmGstin}</span></> : "No GSTIN"}</span>
            </BranchCard>
          ))}
          <BranchCard selected={stored === ALL_BRANCHES} onClick={() => choose(ALL_BRANCHES)}>
            <span className="text-[13.5px] font-medium text-ink">All branches</span>
          </BranchCard>
        </ul>
      </DialogContent>
    </Dialog>
  );
}

/** One choice in the picker. The picked one has an ink border and a tick. */
function BranchCard({ selected, onClick, children }: { selected: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <li>
      <Button
        variant="outline"
        className={`h-auto w-full justify-between gap-3 rounded-card p-3 text-left whitespace-normal pointer-coarse:h-auto ${selected ? "shadow-[inset_0_0_0_1.5px_var(--ink)]" : ""}`}
        onClick={onClick}
        aria-current={selected || undefined}
      >
        <span className="flex min-w-0 flex-col gap-0.5">{children}</span>
        {selected && <Icon name="check" />}
      </Button>
    </li>
  );
}
