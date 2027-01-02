import { useState } from "react";
import { BranchSheet } from "@/access/BranchSheet";
import { useBranches } from "@/access/branch";
import { EntryRow } from "@/access/EntryRow";
import { useAccess } from "@/access/queries";
import { useSession } from "@/api/session";
import { SetUpNote } from "./SetUpNote";
import { PushOffer } from "@/features/alerts/PushOffer";
import { SavedNote } from "@/offline/SavedNote";
import { Card, Empty, Header, Screen } from "@/ui";
import { greeting, today } from "./greeting";

/** The first screen: this person's work in their own order. It comes from the same list as the bottom bar. */
export function HomeScreen() {
  const { person } = useSession();
  const { menu, savedAt, refetch } = useAccess();
  const { branch, canChoose, mustChoose } = useBranches();
  const [later, setLater] = useState(false);
  const now = new Date();
  const entries = [...menu.bar, ...menu.more];
  const place = branch?.name ?? (canChoose ? "All branches" : undefined);
  return (
    <Screen aboveBar onRefresh={refetch} header={<Header title={greeting(now, person?.fullName)} sub={[today(now), place].filter(Boolean).join(" · ")} />}>
      <SavedNote at={savedAt} />
      <SetUpNote />
      <PushOffer />
      {entries.length ? (
        <Card list>
          {entries.map((e) => (
            <EntryRow key={e.key} entry={e} />
          ))}
        </Card>
      ) : (
        <Empty title="There is nothing for you in the app yet. Use Marunthagam on the web, or ask the business owner for access." />
      )}
      <BranchSheet open={mustChoose && !later} onClose={() => setLater(true)} />
    </Screen>
  );
}
