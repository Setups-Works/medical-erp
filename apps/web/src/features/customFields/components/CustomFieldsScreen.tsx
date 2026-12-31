"use client";

import { useState } from "react";
import type { CustomFieldDef } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, ReportPage, Select, type DataColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCustomFieldOptions, useCustomFields } from "../queries";
import { FieldSheet } from "./FieldSheet";

const TYPE_LABEL: Record<string, string> = { TEXT: "Text", NUMBER: "Number", DATE: "Date", LIST: "List" };

/**
 * Custom fields (/admin/custom-fields; PLT-30): the extra fields a business keeps on items, customers and suppliers, and documents. Defining and changing needs customfield.field.manage; the list needs customfield.field.view.
 * The fields show on the record's own screen, where people fill them in.
 */
export function CustomFieldsScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("customfield.field.view");
  const canManage = permissions.has("customfield.field.manage");
  const [target, setTarget] = useState("");
  const options = useCustomFieldOptions();
  const list = useCustomFields(target || undefined, canView);
  const [editing, setEditing] = useState<CustomFieldDef | "new" | null>(null);
  const header = { eyebrow: "Administration", title: "Custom fields", description: "Add your own fields to items, customers, suppliers and documents." };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see this page. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const flags = (f: CustomFieldDef) => (
    <span className="flex flex-wrap gap-1">
      {f.required && <Badge tint="amber">Required</Badge>}
      {f.searchable && <Badge tint="blue">Searchable</Badge>}
      {f.printable && <Badge tint="violet">Printable</Badge>}
      {!f.active && <Badge tint="slate">Off</Badge>}
    </span>
  );
  const edit = (f: CustomFieldDef) => (canManage ? <Button size="sm" variant="ghost" onClick={() => setEditing(f)} data-testid={`cf-edit-${f.key}`}>Edit</Button> : null);
  const columns: DataColumn<CustomFieldDef>[] = [
    { id: "label", header: "Field", track: "minmax(0,1.6fr)", cell: (f) => <><span className="block font-medium text-ink">{f.label}</span><span className="block text-[12.5px] text-ink-3">{f.key}</span></> },
    { id: "target", header: "On", track: "minmax(0,1.2fr)", cell: (f) => f.targetLabel },
    { id: "type", header: "Type", track: "90px", cell: (f) => TYPE_LABEL[f.type ?? "TEXT"] },
    { id: "flags", header: "", track: "minmax(0,1.6fr)", cell: flags },
    { id: "act", header: "", track: "80px", cell: edit },
  ];
  return (
    <ReportPage {...header} actions={canManage ? <Button onClick={() => setEditing("new")} data-testid="cf-new">New field</Button> : undefined}>
      <div className="flex flex-col gap-3" data-testid="cf-page">
        <Select aria-label="Filter by where the field goes" value={target} onValueChange={(v) => setTarget(v === "all" ? "" : v)} options={[{ value: "all", label: "Everywhere" }, ...(options.data?.targets ?? []).map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))]} placeholder="Everywhere" className="w-64" />
        {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the fields.")}</Callout> : (
          <DataList items={list.data ?? []} getKey={(f) => f.id ?? ""} columns={columns}
            stacked={(f) => (<><span className="flex items-center gap-2"><span className="font-medium">{f.label}</span><Badge tint="slate">{TYPE_LABEL[f.type ?? "TEXT"]}</Badge></span><span className="text-[12.5px] text-ink-3">{f.targetLabel}</span>{flags(f)}<span>{edit(f)}</span></>)}
            loading={list.isPending} emptyTitle="No custom fields yet." data-testid="cf-list" />
        )}
      </div>
      <FieldSheet editing={editing} options={options.data} onClose={() => setEditing(null)} />
    </ReportPage>
  );
}
