"use client";

import { useState } from "react";
import type { Category, StorageCondition } from "@meno/api-client";
import { Button, Callout, Checkbox, Icon, Menu, MenuContent, MenuItem, MenuTrigger, PageHeader } from "@meno/ui";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCategories, useStorageConditions } from "../queries";
import { KIND_CATEGORY, KIND_THERAPEUTIC_CLASS } from "../utils";
import { CategoryGroups } from "./CategoryGroups";
import { CategoryNameForm } from "./CategoryNameForm";
import { StorageForm } from "./StorageForm";
import { StorageConditions } from "./StorageConditions";

/**
 * Medicine categories (/masters/categories, CAT-06): categories and therapeutic classes (two levels each) and storage
 * conditions, added, renamed and made inactive here. Needs catalog.item.manage (OW BM IM); the API checks every call.
 * Medicines will point at these once the Add medicine page carries the fields (CAT-25).
 */
type Drawer = { kind: "group"; groupKind: string; parent?: Category; group?: Category } | { kind: "storage"; condition?: StorageCondition } | null;

const NOUN: Record<string, string> = { [KIND_CATEGORY]: "category", [KIND_THERAPEUTIC_CLASS]: "therapeutic class" };

export function CategoriesScreen() {
  const permissions = usePermissions();
  const categories = useCategories();
  const storage = useStorageConditions();
  const [showInactive, setShowInactive] = useState(false);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("catalog.item.manage");

  const [drawer, setDrawer] = useState<Drawer>(null);
  const close = () => setDrawer(null);
  const actions = !denied && (
    <Menu>
      <MenuTrigger asChild>
        <Button data-testid="add-menu">
          Add
          <Icon name="chevron-down" />
        </Button>
      </MenuTrigger>
      <MenuContent>
        <MenuItem onSelect={() => setDrawer({ kind: "group", groupKind: KIND_CATEGORY })} data-testid="add-category">
          Add category
        </MenuItem>
        <MenuItem onSelect={() => setDrawer({ kind: "group", groupKind: KIND_THERAPEUTIC_CLASS })} data-testid="add-therapeutic_class">
          Add therapeutic class
        </MenuItem>
        <MenuItem onSelect={() => setDrawer({ kind: "storage" })} data-testid="add-storage">
          Add storage condition
        </MenuItem>
      </MenuContent>
    </Menu>
  );
  const header = <PageHeader title="Medicine categories" description="How medicines are grouped and stored." className="mb-0" actions={actions} />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to change medicine categories. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (categories.isError || storage.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void Promise.all([categories.refetch(), storage.refetch()])}>
              Try again
            </Button>
          }
        >
          {problemMessage(categories.error ?? storage.error, "Couldn't load the categories.")}
        </Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {header}
      <label className="flex min-h-8 w-fit cursor-pointer items-center gap-2 text-[13px] text-ink-2 pointer-coarse:min-h-10">
        <Checkbox checked={showInactive} onChange={(e) => setShowInactive(e.target.checked)} />
        Show inactive
      </label>
      <div className="grid gap-4 lg:grid-cols-2 lg:gap-6">
        {[
          { kind: KIND_CATEGORY, title: "Categories" },
          { kind: KIND_THERAPEUTIC_CLASS, title: "Therapeutic classes" },
        ].map((g) => (
          <CategoryGroups
            key={g.kind}
            kind={g.kind}
            title={g.title}
            rows={categories.data}
            loading={categories.isPending}
            showInactive={showInactive}
            canManage
            onAddChild={(parent) => setDrawer({ kind: "group", groupKind: g.kind, parent })}
            onRename={(group) => setDrawer({ kind: "group", groupKind: g.kind, group })}
          />
        ))}
      </div>
      <StorageConditions rows={storage.data} loading={storage.isPending} showInactive={showInactive} onEdit={(condition) => setDrawer({ kind: "storage", condition })} />
      <FormSheet
        open={drawer?.kind === "group"}
        title={drawer?.kind === "group" ? (drawer.group ? `Rename ${NOUN[drawer.groupKind]}` : drawer.parent ? "Add sub-group" : `Add ${NOUN[drawer.groupKind]}`) : ""}
        onClose={close}
      >
        {drawer?.kind === "group" && <CategoryNameForm kind={drawer.groupKind} parentId={drawer.parent?.id} group={drawer.group} label={drawer.parent ? `New sub-group of ${drawer.parent.name}` : "Name"} onDone={close} />}
      </FormSheet>
      <FormSheet open={drawer?.kind === "storage"} title={drawer?.kind === "storage" && drawer.condition ? "Edit storage condition" : "Add storage condition"} onClose={close}>
        {drawer?.kind === "storage" && <StorageForm condition={drawer.condition} onDone={close} />}
      </FormSheet>
    </div>
  );
}
