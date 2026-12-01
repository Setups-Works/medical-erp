"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError, type Salt } from "@meno/api-client";
import { Badge, Button, Callout, Card, EmptyState, Field, Icon, Input, Pagination, Skeleton } from "@meno/ui";
import { saltForm, type SaltForm } from "@meno/validation";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { applyApiError, problemMessage } from "@/lib/problem";
import { SALT_PAGE_SIZE, useCreateSalt, useSalts, useUpdateSalt } from "../queries";
import { searchTerm } from "../utils";

type Editing = { mode: "add" } | { mode: "rename"; salt: Salt } | null;

/**
 * The salt master (CAT-15): active ingredients by name, searched and paged on the server. Adding, renaming and
 * making inactive need catalog.item.manage (`canManage`); everyone who can open the page can read. Never deleted. The API
 * refuses a name that already exists in any case or spacing, and a salt that an active composition uses can't go inactive.
 */
export function SaltList({ canManage, showInactive }: { canManage: boolean; showInactive: boolean }) {
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<Editing>(null);
  const [error, setError] = useState<string | null>(null);
  const update = useUpdateSalt();
  const salts = useSalts({ q, active: showInactive ? undefined : true }, page);
  const total = salts.data?.totalItems ?? 0;

  useEffect(() => setPage(0), [q, showInactive]);

  const toggle = async (s: Salt) => {
    setError(null);
    try {
      await update.mutateAsync({ id: s.id ?? "", body: { name: s.name ?? "", active: !s.active }, version: s.version ?? 0 });
    } catch (e) {
      setError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? "Someone else changed this salt. The list has been refreshed; try again." : problemMessage(e, "Couldn't save the change."));
    }
  };

  return (
    <Card className="flex flex-col gap-3" data-testid="salts">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[13.5px] font-medium text-ink">Salts</h2>
        {canManage && (
          <Button variant="outline" size="sm" onClick={() => setEditing({ mode: "add" })} data-testid="add-salt">
            Add salt
          </Button>
        )}
      </div>
      <div className="relative flex items-center">
        <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
        <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search salts" aria-label="Search salts" className="pl-9" data-testid="salt-search" />
      </div>
      {error && <Callout tone="critical">{error}</Callout>}
      {editing?.mode === "add" && <SaltNameForm label="New salt" onDone={() => setEditing(null)} />}
      {salts.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void salts.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(salts.error, "Couldn't load the salts.")}
        </Callout>
      ) : salts.isPending ? (
        <Skeleton className="h-32" />
      ) : (salts.data?.items ?? []).length === 0 ? (
        <EmptyState title={q ? "No salts match." : "No salts yet."} />
      ) : (
        <ul className="flex flex-col divide-y divide-line" data-testid="salt-list">
          {(salts.data?.items ?? []).map((s) => (
            <li key={s.id} className="py-2">
              {editing?.mode === "rename" && editing.salt.id === s.id ? (
                <SaltNameForm salt={s} label="Name" onDone={() => setEditing(null)} />
              ) : (
                <div className="flex min-h-8 flex-wrap items-center gap-x-3 gap-y-1">
                  <span className={s.active ? "text-[13.5px] text-ink" : "text-[13.5px] text-ink-3"}>{s.name}</span>
                  {!s.active && <Badge tint="slate">Inactive</Badge>}
                  {canManage && (
                    <span className="ml-auto flex items-center gap-1">
                      <Button variant="ghost" size="sm" onClick={() => setEditing({ mode: "rename", salt: s })} aria-label={`Rename ${s.name}`}>
                        Rename
                      </Button>
                      <Button variant="ghost" size="sm" onClick={() => void toggle(s)}>
                        {s.active ? "Make inactive" : "Make active"}
                      </Button>
                    </span>
                  )}
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={SALT_PAGE_SIZE} totalItems={total} totalPages={salts.data?.totalPages ?? 0} onPageChange={setPage} busy={salts.isFetching} noun="salts" />
    </Card>
  );
}

/** One name field: Enter saves, Esc cancels; the API's answer (already in the list, …) shows under the field. */
function SaltNameForm({ salt, label, onDone }: { salt?: Salt; label: string; onDone: () => void }) {
  const create = useCreateSalt();
  const update = useUpdateSalt();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<SaltForm>({ resolver: zodResolver(saltForm), defaultValues: { name: salt?.name ?? "" } });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (salt) await update.mutateAsync({ id: salt.id ?? "", body: { name: v.name, active: salt.active ?? true }, version: salt.version ?? 0 });
      else await create.mutateAsync({ name: v.name });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { CATALOG_SALT_NAME_TAKEN: "name" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-2">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex flex-wrap items-start gap-2">
        <Field label={label} error={errors.name?.message} className="min-w-48 flex-1">
          <Input
            autoComplete="off"
            autoFocus
            {...form.register("name")}
            onKeyDown={(e) => {
              if (e.key === "Escape") {
                e.preventDefault();
                e.stopPropagation();
                onDone();
              }
            }}
          />
        </Field>
        <div className="flex items-center gap-1 pt-6 pointer-coarse:pt-7">
          <Button type="submit" size="sm" loading={isSubmitting}>
            Save
          </Button>
          <Button variant="ghost" size="sm" onClick={onDone}>
            Cancel
          </Button>
        </div>
      </div>
    </form>
  );
}
