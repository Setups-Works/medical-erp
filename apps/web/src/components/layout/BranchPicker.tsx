"use client";

import { Button, Dialog, DialogContent, Icon } from "@meno/ui";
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
        <ul className="flex max-h-[60vh] flex-col gap-1 overflow-y-auto">
          {[...items.map((b) => ({ id: b.id ?? "", name: b.name })), { id: ALL_BRANCHES, name: "All branches" }].map((b) => (
            <li key={b.id}>
              <Button variant="ghost" className="w-full justify-between" onClick={() => choose(b.id)} aria-current={stored === b.id || undefined}>
                <span className="min-w-0 truncate">{b.name}</span>
                {stored === b.id && <Icon name="check" />}
              </Button>
            </li>
          ))}
        </ul>
      </DialogContent>
    </Dialog>
  );
}
