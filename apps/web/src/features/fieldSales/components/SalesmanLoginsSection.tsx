"use client";

import { toast } from "sonner";
import { Callout, DataTable, Select } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useSalesmanLogins, useSetSalesmanLogin } from "../queries";

const NOBODY = "NONE";

/** Which login works as which salesman. Needs fieldsales.team.manage. */
export function SalesmanLoginsSection() {
  const logins = useSalesmanLogins(true);
  const set = useSetSalesmanLogin();
  return (
    <section className="flex flex-col gap-3" aria-label="Salesman logins" data-testid="field-logins">
      <div>
        <h2 className="text-[15px] font-medium text-ink">Who works as which salesman</h2>
        <p className="text-[13px] text-ink-3">Invite the person as a Sales representative first. They see only the customers that have this salesman.</p>
      </div>
      {logins.isError ? (
        <Callout tone="critical">{problemMessage(logins.error, "Couldn't load the logins.")}</Callout>
      ) : (
        <DataTable
          label="Salesman logins"
          rows={logins.data?.salesmen ?? []}
          getKey={(s) => s.salesmanId ?? ""}
          loading={logins.isPending}
          emptyTitle="No salesmen yet. Add them under Masters, Salesmen."
          columns={[
            { key: "code", header: "Code", cell: (s) => <span className="font-mono">{s.salesmanCode}</span> },
            { key: "name", header: "Salesman", cell: (s) => s.salesmanName },
            {
              key: "login",
              header: "Login",
              cell: (s) => (
                <Select
                  aria-label={`Login of ${s.salesmanName}`}
                  value={s.userId ?? NOBODY}
                  disabled={set.isPending}
                  onValueChange={(v) =>
                    set.mutate({ salesmanId: s.salesmanId ?? "", userId: v === NOBODY ? undefined : v }, { onSuccess: () => toast.success("Saved."), onError: (e) => toast.error(problemMessage(e)) })
                  }
                  options={[{ value: NOBODY, label: "Nobody" }, ...(logins.data?.people ?? []).map((p) => ({ value: p.userId ?? "", label: p.name ?? "" }))]}
                />
              ),
            },
          ]}
        />
      )}
    </section>
  );
}
