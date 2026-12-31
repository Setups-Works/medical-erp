"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Badge, Button, Callout, Card, DataTable, DatePicker, Field, Input, formatDate } from "@marunthagam/ui";
import { followUpForm, type FollowUpValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { indiaToday } from "@/features/platform/utils";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { CustomerPick, type PickedCustomer } from "./CustomerPick";

const EMPTY: FollowUpValues = { title: "", dueDate: "", assignee: "" };

export function FollowUps() {
  const manage = usePermissions().has("crm.followup.manage");
  const qc = useQueryClient();
  const list = useQuery({ queryKey: keys.followUps, queryFn: () => api.get("/api/v1/crm/follow-ups") });
  const done = useMutation({
    mutationFn: (id: string) => api.post("/api/v1/crm/follow-ups/{id}/done", { params: { id } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.followUps }),
  });
  return (
    <div className="flex flex-col gap-4">
      {list.isError && <Callout tone="critical">{problemMessage(list.error, "Couldn't load the follow-ups.")}</Callout>}
      {done.isError && <Callout tone="critical">{problemMessage(done.error, "Couldn't close the follow-up.")}</Callout>}
      {manage && <AddForm />}
      <DataTable
        label="Follow-ups"
        rows={list.data?.items ?? []}
        getKey={(r) => r.id ?? ""}
        loading={list.isPending}
        emptyTitle="Nothing to follow up."
        columns={[
          { key: "due", header: "Due", cell: (r) => (r.dueDate ? formatDate(r.dueDate) : "") },
          { key: "title", header: "What to do", cell: (r) => r.title },
          { key: "customer", header: "Customer", cell: (r) => r.customer ?? "" },
          { key: "who", header: "Who", cell: (r) => r.assignee ?? "" },
          {
            key: "state",
            header: "",
            cell: (r) =>
              r.done ? (
                <Badge tint="green">Done</Badge>
              ) : (
                <span className="flex items-center gap-2">
                  {(r.dueDate ?? "") < indiaToday() && <Badge tint="red">Overdue</Badge>}
                  {manage && (
                    <Button size="sm" variant="ghost" onClick={() => done.mutate(r.id ?? "")}>
                      Mark done
                    </Button>
                  )}
                </span>
              ),
          },
        ]}
      />
    </div>
  );
}

function AddForm() {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [taskId, setTaskId] = useState(() => crypto.randomUUID());
  const [customer, setCustomer] = useState<PickedCustomer | null>(null);
  const form = useForm<FollowUpValues>({ resolver: zodResolver(followUpForm), defaultValues: EMPTY });
  const add = useMutation({
    mutationFn: (v: FollowUpValues) => api.post("/api/v1/crm/follow-ups", { body: { id: taskId, partyId: customer?.id, title: v.title, dueDate: v.dueDate, assignee: v.assignee || undefined } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.followUps }),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await add.mutateAsync(v);
      setTaskId(crypto.randomUUID());
      setCustomer(null);
      form.reset(EMPTY);
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <Card className="flex flex-col gap-3 p-4">
      <CustomerPick picked={customer} onPick={setCustomer} />
      <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-3" data-testid="follow-up-form">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="What to do" error={errors.title?.message}>
          <Input maxLength={200} {...form.register("title")} />
        </Field>
        <Field label="Due on" error={errors.dueDate?.message}>
          <Controller control={form.control} name="dueDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} />} />
        </Field>
        <Field label="Who does it" error={errors.assignee?.message}>
          <Input maxLength={100} {...form.register("assignee")} />
        </Field>
        <div>
          <Button type="submit" size="sm" loading={add.isPending}>
            Add follow-up
          </Button>
        </div>
      </form>
    </Card>
  );
}
