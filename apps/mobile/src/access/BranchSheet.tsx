import { ALL_BRANCHES, useSession } from "@/api/session";
import { ChoiceSheet } from "@/ui";
import { chooseBranch, useBranches } from "./branch";

export function BranchSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { branches } = useBranches();
  const { branch: stored } = useSession();
  return (
    <ChoiceSheet
      open={open}
      onClose={onClose}
      title="Choose your branch"
      value={stored}
      options={[...branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "", sub: [b.headOffice ? "Head office" : null, b.code, b.city].filter(Boolean).join(" · ") })), { value: ALL_BRANCHES, label: "All branches" }]}
      onChoose={(id) => {
        chooseBranch(id);
        onClose();
      }}
    />
  );
}
