import { ALL_BRANCHES, useSession } from "@/api/session";
import { Card, Icon, ListRow, Sheet } from "@/ui";
import { chooseBranch, useBranches } from "./branch";

export function BranchSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { branches } = useBranches();
  const { branch: stored } = useSession();
  const row = (id: string, title: string, sub?: string) => (
    <ListRow
      key={id}
      title={title}
      sub={sub}
      selected={stored === id}
      right={stored === id ? <Icon name="check" color="accent" /> : <></>}
      onPress={() => {
        chooseBranch(id);
        onClose();
      }}
    />
  );
  return (
    <Sheet open={open} onClose={onClose} title="Choose your branch">
      <Card list>
        {branches.map((b) => row(b.id ?? "", b.name ?? "", [b.headOffice ? "Head office" : null, b.code, b.city].filter(Boolean).join(" · ")))}
        {row(ALL_BRANCHES, "All branches")}
      </Card>
    </Sheet>
  );
}
