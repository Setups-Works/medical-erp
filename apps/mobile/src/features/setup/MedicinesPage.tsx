import { useState } from "react";
import { useAccess } from "@/access/queries";
import { problemMessage } from "@/api/problem";
import { Callout, Card, ListRow } from "@/ui";
import { ImportSheet } from "./ImportSheet";
import { MedicineSheet } from "./MedicineSheet";
import { useChooseData, useMedicineCount } from "./queries";
import { StepScreen, useWay } from "./StepScreen";

/** Medicines one by one or from a file. Nobody has to: a shop may add them as it buys them. */
export function MedicinesPage() {
  const { next } = useWay();
  const { has } = useAccess();
  const mayAdd = has("catalog.item.manage");
  const mayImport = has("imports.job.manage");
  const count = useMedicineCount(has("catalog.item.view"));
  const choose = useChooseData();
  const [open, setOpen] = useState<"add" | "import" | null>(null);
  const [imported, setImported] = useState(false);
  // The server's own names for how the data came in (`onboarding_data_path`).
  const go = () => choose.mutate(imported ? "TEMPLATES" : "START_FRESH", { onSuccess: () => void next() });
  return (
    <StepScreen title="First medicines" sub="Add a few now, or add medicines later as you buy them." problem={choose.isError ? problemMessage(choose.error, "Couldn't save your choice.") : null} busy={choose.isPending} onContinue={go}>
      {count.data ? <Callout tone="success">{count.data === 1 ? "1 medicine is in your list." : `${count.data} medicines are in your list.`}</Callout> : null}
      {mayAdd || mayImport ? (
        <Card list>
          {mayAdd ? <ListRow icon="plus" title="Add a medicine" sub="Scan or type it. Good for the first few." onPress={() => setOpen("add")} /> : null}
          {mayImport ? <ListRow icon="upload" title="Import a file" sub="An Excel or CSV list of medicines or stock." onPress={() => setOpen("import")} /> : null}
        </Card>
      ) : (
        <Callout>You don&apos;t have permission to add medicines. Ask the business owner for access.</Callout>
      )}
      <MedicineSheet open={open === "add"} onClose={() => setOpen(null)} />
      <ImportSheet
        open={open === "import"}
        onClose={() => setOpen(null)}
        onImported={() => {
          setImported(true);
          void count.refetch();
        }}
      />
    </StepScreen>
  );
}
