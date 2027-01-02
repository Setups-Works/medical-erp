import { zodResolver } from "@hookform/resolvers/zod";
import type { OnboardingOptions, SettingInfo } from "@marunthagam/api-client";
import { configurationStep, type SettingDefinition } from "@marunthagam/validation";
import { useMemo, useState } from "react";
import { useForm } from "react-hook-form";
import { useAccess } from "@/access/queries";
import { applyApiError } from "@/api/problem";
import { Button, Callout, Card, ListRow, Section } from "@/ui";
import { ChoiceField, TextField, toOptions } from "./fields";
import { useConfiguration, useFirstBill, useOptions, useSaveConfiguration } from "./queries";
import { StepScreen, useWay } from "./StepScreen";

const WORDS = { title: "Billing preferences", sub: "The usual settings are filled in. You can change them in Settings at any time." };
type Setting = SettingInfo & { key: string };
/** A form reads "." as a field inside a field. */
const toField = (key: string) => key.replaceAll(".", "__");
const YES_NO = [{ value: "true", label: "Yes" }, { value: "false", label: "No" }];

export function PreferencesPage() {
  const options = useOptions();
  const current = useConfiguration();
  return options.data && current.data ? <Form options={options.data} current={current.data} /> : <StepScreen {...WORDS} wait={[options, current]} onContinue={() => undefined} />;
}

function Form({ options, current }: { options: OnboardingOptions; current: Record<string, string> }) {
  const { next } = useWay();
  const save = useSaveConfiguration();
  const bill = useFirstBill(useAccess().has("tenancy.numbering.manage"));
  const [problem, setProblem] = useState<string | null>(null);
  const [changing, setChanging] = useState(false);
  const settings = useMemo(() => (options.settings ?? []).filter((d): d is Setting => !!d.key), [options.settings]);
  const lists = useMemo(() => options.lists ?? {}, [options.lists]);
  const schema = useMemo(() => configurationStep(settings.map((d) => ({ ...d, key: toField(d.key) })) as SettingDefinition[], lists), [settings, lists]);
  const { control, handleSubmit, setError, getValues } = useForm<Record<string, string>>({
    resolver: zodResolver(schema),
    defaultValues: Object.fromEntries(settings.map((d) => [toField(d.key), current[d.key] ?? d.defaultValue ?? ""])),
  });
  const submit = handleSubmit(
    async (values) => {
      setProblem(null);
      try {
        await save.mutateAsync(Object.fromEntries(settings.map((d) => [d.key, values[toField(d.key)] ?? ""])));
        await next();
      } catch (e) {
        setChanging(true);
        setProblem(applyApiError(e, (key, error) => setError(toField(key), error)));
      }
    },
    () => setChanging(true),
  );
  const known = (lists.setting_group ?? []).map((g) => g.code ?? "");
  const groups = [...new Set([...known, ...settings.map((d) => d.groupCode ?? "")])].map((code) => ({ code, label: lists.setting_group?.find((g) => g.code === code)?.label ?? code, settings: settings.filter((d) => (d.groupCode ?? "") === code) })).filter((g) => g.settings.length);
  const choices = (d: Setting) => (d.type === "BOOLEAN" ? YES_NO : toOptions(lists[d.listCode ?? ""]));
  const inWords = (d: Setting) => {
    const value = getValues(toField(d.key));
    return (d.type === "BOOLEAN" || d.type === "LIST" ? choices(d).find((o) => o.value === value)?.label : value) || "Not set";
  };
  return (
    <StepScreen {...WORDS} problem={problem} busy={save.isPending} onContinue={() => void submit()}>
      {bill.data ? <Callout tone="success" title="Bill numbers are ready">{`The next bill of your first branch is ${bill.data}.`}</Callout> : null}
      {groups.map((g) => (
        <Section key={g.code} title={g.label}>
          {changing ? (
            g.settings.map((d) => {
              const common = { control, name: toField(d.key), label: d.label || d.key, hint: d.help || undefined };
              if (d.type === "BOOLEAN" || d.type === "LIST") return <ChoiceField key={d.key} {...common} options={choices(d)} placeholder="Choose one" />;
              return <TextField key={d.key} {...common} keyboardType={d.type === "INTEGER" ? "number-pad" : "default"} maxLength={d.type === "TEXT" ? d.max : undefined} multiline={d.type === "TEXT" && (d.max ?? 0) > 100} />;
            })
          ) : (
            <Card list>
              {g.settings.map((d) => (
                <ListRow key={d.key} title={d.label || d.key} sub={inWords(d)} />
              ))}
            </Card>
          )}
        </Section>
      ))}
      {changing ? null : <Button variant="outline" title="Change these settings" onPress={() => setChanging(true)} />}
    </StepScreen>
  );
}
