"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError, type Category } from "@meno/api-client";
import { Badge, Button, Callout, Card, EmptyState, Field, Input, Skeleton } from "@meno/ui";
import { categoryForm, type CategoryForm } from "@meno/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCreateCategory, useUpdateCategory } from "../queries";
import { groupTree } from "../utils";

/** What the inline form is doing: adding at the top, adding under a group, or renaming one. */
type Editing = { mode: "add"; parentId?: string } | { mode: "rename"; group: Category } | null;

const NAME_ERRORS = { CATALOG_CATEGORY_NAME_TAKEN: "name" } as const;

/**
 * One kind of group (categories or therapeutic classes) as a two-level tree with inline add, rename and
 * make-inactive / active. Groups are never deleted (catalog rule 3). The API refuses a third level, a parent made
 * inactive while sub-groups are active, and a duplicate name; its message is shown where it belongs.
 */
export function CategoryGroups({ kind, title, noun, rows, loading, showInactive }: { kind: string; title: string; noun: string; rows: Category[] | undefined; loading: boolean; showInactive: boolean }) {
  const [editing, setEditing] = useState<Editing>(null);
  const [error, setError] = useState<string | null>(null);
  const update = useUpdateCategory();
  const tree = groupTree(rows ?? [], kind, showInactive);

  const toggle = async (g: Category) => {
    setError(null);
    try {
      await update.mutateAsync({ id: g.id ?? "", body: { name: g.name ?? "", active: !g.active }, version: g.version ?? 0 });
    } catch (e) {
      setError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? "Someone else changed this group. The list has been refreshed; try again." : problemMessage(e, "Couldn't save the change."));
    }
  };

  const slug = kind.toLowerCase();
  return (
    <Card className="flex flex-col gap-3" data-testid={`groups-${slug}`}>
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-[13.5px] font-medium text-ink">{title}</h2>
        <Button variant="outline" size="sm" onClick={() => setEditing({ mode: "add" })} data-testid={`add-${slug}`}>
          Add {noun}
        </Button>
      </div>
      {error && <Callout tone="critical">{error}</Callout>}
      {editing?.mode === "add" && !editing.parentId && <NameForm kind={kind} label={`New ${noun}`} onDone={() => setEditing(null)} />}
      {loading ? (
        <Skeleton className="h-24" />
      ) : tree.length === 0 ? (
        <EmptyState title={`No ${title.toLowerCase()} yet.`} />
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {tree.map(({ group, children }) => (
            <li key={group.id} className="flex flex-col gap-1 py-2">
              <GroupRow group={group} editing={editing} setEditing={setEditing} onToggle={() => void toggle(group)} onAddChild={group.active ? () => setEditing({ mode: "add", parentId: group.id }) : undefined} />
              {(children.length > 0 || (editing?.mode === "add" && editing.parentId === group.id)) && (
                <ul className="ml-4 flex flex-col gap-1 border-l border-line pl-3">
                  {editing?.mode === "add" && editing.parentId === group.id && (
                    <li>
                      <NameForm kind={kind} parentId={group.id} label={`New sub-group of ${group.name}`} onDone={() => setEditing(null)} />
                    </li>
                  )}
                  {children.map((c) => (
                    <li key={c.id}>
                      <GroupRow group={c} editing={editing} setEditing={setEditing} onToggle={() => void toggle(c)} />
                    </li>
                  ))}
                </ul>
              )}
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}

function GroupRow({ group, editing, setEditing, onToggle, onAddChild }: { group: Category; editing: Editing; setEditing: (e: Editing) => void; onToggle: () => void; onAddChild?: () => void }) {
  if (editing?.mode === "rename" && editing.group.id === group.id) {
    return <NameForm kind={group.kind ?? ""} group={group} label="Name" onDone={() => setEditing(null)} />;
  }
  return (
    <div className="flex min-h-8 flex-wrap items-center gap-x-3 gap-y-1">
      <span className={group.active ? "text-[13.5px] text-ink" : "text-[13.5px] text-ink-3"}>{group.name}</span>
      {!group.active && <Badge tint="slate">Inactive</Badge>}
      <span className="ml-auto flex items-center gap-1">
        {onAddChild && (
          <Button variant="ghost" size="sm" onClick={onAddChild}>
            Add sub-group
          </Button>
        )}
        <Button variant="ghost" size="sm" onClick={() => setEditing({ mode: "rename", group })} aria-label={`Rename ${group.name}`}>
          Rename
        </Button>
        <Button variant="ghost" size="sm" onClick={onToggle}>
          {group.active ? "Make inactive" : "Make active"}
        </Button>
      </span>
    </div>
  );
}

/** One name field: Enter saves, Esc cancels. Shows the API's answer (name taken, and so on) under the field. */
function NameForm({ kind, parentId, group, label, onDone }: { kind: string; parentId?: string; group?: Category; label: string; onDone: () => void }) {
  const create = useCreateCategory();
  const update = useUpdateCategory();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CategoryForm>({ resolver: zodResolver(categoryForm), defaultValues: { name: group?.name ?? "" } });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (group) await update.mutateAsync({ id: group.id ?? "", body: { name: v.name, active: group.active ?? true }, version: group.version ?? 0 });
      else await create.mutateAsync({ kind, parentId, name: v.name });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, NAME_ERRORS));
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
