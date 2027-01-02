import { zodResolver } from "@hookform/resolvers/zod";
import type { BranchDetails, BranchView } from "@marunthagam/api-client";
import { BRANCH_CODE_FIELDS, type BranchForm, branchStep, type BranchStep } from "@marunthagam/validation";
import { useState } from "react";
import { type UseFormReturn, useForm } from "react-hook-form";
import { applyApiError } from "@/api/problem";
import { Badge, Button, Callout, Card, ListRow, type SelectOption } from "@/ui";
import { type Address, AddressFields } from "./AddressFields";
import { TextField } from "./fields";
import { useBranches, useCompany, useOptions, useSaveBranch } from "./queries";
import { StepScreen, useWay } from "./StepScreen";

const WORDS = { title: "Your branch", sub: "Your shop and its address. The first one is the head office." };

export function BranchPage() {
  const { next } = useWay();
  const options = useOptions();
  const branches = useBranches();
  const company = useCompany();
  const [editing, setEditing] = useState<string | null>(null);
  if (!options.data || !branches.data || company.data === undefined) return <StepScreen {...WORDS} wait={[options, branches, company]} onContinue={() => undefined} />;
  const list = branches.data.branches ?? [];
  const states = (options.data.states ?? []).map((s) => ({ value: s.code ?? "", label: s.name ?? "" }));
  const first = list.length === 0;
  if (first || editing) {
    const branch = list.find((b) => b.id === editing);
    return <Form key={editing ?? "first"} branch={branch} suggestion={(first && branches.data.suggestion) || undefined} state={company.data?.stateCode ?? ""} states={states} onDone={first ? next : async () => setEditing(null)} first={first} onCancel={() => setEditing(null)} />;
  }
  return (
    <StepScreen {...WORDS} onContinue={() => void next()}>
      <Card list>
        {list.map((b) => (
          <ListRow key={b.id} icon="store" title={b.details?.name ?? ""} badge={b.headOffice ? <Badge tint="blue">Head office</Badge> : undefined} sub={[b.details?.code, b.details?.addressLine1, b.details?.city, b.details?.pin].filter(Boolean).join(", ")} onPress={() => setEditing(b.id ?? null)} />
        ))}
      </Card>
      <Button variant="outline" icon="plus" title="Add another branch" onPress={() => setEditing("new")} />
    </StepScreen>
  );
}

type FormProps = { branch?: BranchView; suggestion?: BranchDetails; state: string; states: readonly SelectOption[]; first: boolean; onDone: () => Promise<void>; onCancel: () => void };

function Form({ branch, suggestion, state, states, first, onDone, onCancel }: FormProps) {
  const save = useSaveBranch();
  const [problem, setProblem] = useState<string | null>(null);
  const d = branch?.details ?? suggestion;
  const form = useForm<BranchForm, unknown, BranchStep>({
    resolver: zodResolver(branchStep),
    defaultValues: { name: d?.name ?? "", code: d?.code ?? "", addressLine1: d?.addressLine1 ?? "", addressLine2: d?.addressLine2 ?? "", pin: d?.pin ?? "", city: d?.city ?? "", district: d?.district ?? "", stateCode: d?.stateCode ?? state },
  });
  const submit = form.handleSubmit(async (body) => {
    setProblem(null);
    try {
      await save.mutateAsync({ id: branch?.id, body });
      await onDone();
    } catch (e) {
      setProblem(applyApiError(e, form.setError, BRANCH_CODE_FIELDS));
    }
  });
  return (
    <StepScreen {...WORDS} title={first ? WORDS.title : branch ? "Edit branch" : "New branch"} problem={problem} busy={save.isPending} button={first ? "Continue" : branch ? "Save branch" : "Add branch"} onContinue={() => void submit()}>
      {suggestion ? <Callout>Filled from your company address. Change anything that differs.</Callout> : null}
      <TextField control={form.control} name="name" label="Branch name" autoCapitalize="words" />
      <TextField control={form.control} name="code" label="Code" hint="Used in bill numbers." upper maxLength={10} />
      <AddressFields form={form as unknown as UseFormReturn<Address>} states={states} stateHint={form.getValues("stateCode") ? "A branch must be in the company's state." : undefined} />
      {first ? null : <Button variant="ghost" title="Cancel" onPress={onCancel} />}
    </StepScreen>
  );
}
