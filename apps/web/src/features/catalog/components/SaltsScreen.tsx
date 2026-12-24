"use client";

import { useState } from "react";
import type { Salt } from "@marunthagam/api-client";
import { Button, Callout, Segmented, Icon, Menu, MenuContent, MenuItem, MenuTrigger, PageHeader } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { useSaltOptions } from "../queries";
import { STATUS_OPTIONS, type StatusFilter } from "../utils";
import { CompositionForm } from "./CompositionForm";
import { CompositionList } from "./CompositionList";
import { SaltNameForm } from "./SaltNameForm";
import { SaltList } from "./SaltList";

/**
 * Generic / salt master (/masters/salts, CAT-15): the salts, and the compositions (salt + strength + unit sets) built from
 * them, each stored once. Reading needs catalog.item.view; adding, renaming and making inactive need
 * catalog.item.manage. The API checks every call. Medicines will point at a composition once the Add medicine page
 * carries the field (CAT-01 / CAT-25); until then the medicine's composition stays text.
 */
type Drawer = { kind: "salt"; salt?: Salt } | { kind: "composition" } | null;

export function SaltsScreen() {
  const permissions = usePermissions();
  const [status, setStatus] = useState<StatusFilter>("ACTIVE");
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("catalog.item.view");
  const [drawer, setDrawer] = useState<Drawer>(null);
  const options = useSaltOptions();
  const canManage = permissions.has("catalog.item.manage");
  const close = () => setDrawer(null);
  const actions = canManage && (
    <Menu>
      <MenuTrigger asChild>
        <Button data-testid="add-menu">
          Add
          <Icon name="chevron-down" />
        </Button>
      </MenuTrigger>
      <MenuContent>
        <MenuItem onSelect={() => setDrawer({ kind: "salt" })} data-testid="add-salt">
          Add salt
        </MenuItem>
        <MenuItem onSelect={() => setDrawer({ kind: "composition" })} data-testid="add-composition">
          Add composition
        </MenuItem>
      </MenuContent>
    </Menu>
  );
  const header = <PageHeader eyebrow="Masters" title="Generic / salt master" description="Active ingredients and the strengths they come in. The same composition is never stored twice." className="mb-0" actions={actions} />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have access to the salt master. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {header}
      <div>
        <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as StatusFilter)} options={STATUS_OPTIONS} />
      </div>
      <div className="grid gap-4 lg:grid-cols-2 lg:gap-6">
        <SaltList canManage={canManage} status={status} onRename={(salt) => setDrawer({ kind: "salt", salt })} />
        <CompositionList canManage={canManage} status={status} />
      </div>
      <FormSheet open={drawer?.kind === "salt"} title={drawer?.kind === "salt" && drawer.salt ? "Rename salt" : "Add salt"} onClose={close}>
        <SaltNameForm salt={drawer?.kind === "salt" ? drawer.salt : undefined} onDone={close} />
      </FormSheet>
      <FormSheet open={drawer?.kind === "composition" && !!options.data} title="Add composition" onClose={close}>
        {options.data && <CompositionForm units={options.data} onDone={close} />}
      </FormSheet>
    </div>
  );
}
