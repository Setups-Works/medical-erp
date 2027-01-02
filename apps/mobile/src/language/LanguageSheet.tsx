import { problemMessage } from "@/api/problem";
import { Callout, ChoiceSheet } from "@/ui";
import { useMyLanguage, useSetMyLanguage } from "./language";

const BUSINESS = "BUSINESS";

export function LanguageSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  const mine = useMyLanguage().data?.data;
  const save = useSetMyLanguage();
  const close = () => {
    save.reset();
    onClose();
  };
  return (
    <ChoiceSheet
      open={open}
      onClose={close}
      title="Language"
      description="Some text stays in English for now, and so do printed papers."
      value={mine?.own ?? BUSINESS}
      options={[{ value: BUSINESS, label: "Same as the business" }, ...(mine?.choices ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))]}
      saving={save.isPending ? (save.variables ?? BUSINESS) : undefined}
      onChoose={(v) => save.mutate(v === BUSINESS ? null : v, { onSuccess: close })}
    >
      {save.isError ? <Callout tone="critical">{problemMessage(save.error, "Couldn’t change the language.")}</Callout> : null}
    </ChoiceSheet>
  );
}
