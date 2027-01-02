import { zodResolver } from "@hookform/resolvers/zod";
import type { Readiness } from "@marunthagam/api-client";
import { formatDate } from "@marunthagam/ui/format";
import { goLiveStep, READINESS_WORDS } from "@marunthagam/validation";
import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { applyApiError } from "@/api/problem";
import { Callout, Card, Checkbox, ListRow, Text } from "@/ui";
import { DateField } from "./fields";
import { today } from "./LicencePage";
import { useGoLive, useReadiness } from "./queries";
import { StepScreen, useWay } from "./StepScreen";
import { fixOf, PAGE_WORDS } from "./steps";

const WORDS = { title: "Go live", sub: "When every check passes, pick your first billing day. After this, set-up details change only in Settings." };

export function GoLivePage() {
  const readiness = useReadiness();
  const data = readiness.data;
  if (!data) return <StepScreen {...WORDS} wait={[readiness]} onContinue={() => undefined} />;
  if (data.ready) return <Form readiness={data} />;
  return (
    <StepScreen {...WORDS} button="Check again" busy={readiness.isFetching} onContinue={() => void readiness.refetch()}>
      <Callout tone="warning">This is still missing before you can bill.</Callout>
      <Checks readiness={data} />
    </StepScreen>
  );
}

function Checks({ readiness }: { readiness: Readiness }) {
  const { go } = useWay();
  const checks = readiness.checks ?? [];
  return (
    <Card list>
      {[...checks.filter((c) => !c.passed), ...checks.filter((c) => c.passed)].map((c) => {
        const fix = fixOf(c.code);
        const words = READINESS_WORDS[c.code ?? ""] ?? (fix && PAGE_WORDS[fix] ? `${PAGE_WORDS[fix]} complete` : (c.message ?? c.code ?? ""));
        return <ListRow key={c.code} icon={c.passed ? "check" : "x"} iconColor={c.passed ? "success" : "critical"} title={words} sub={c.passed ? "Done" : fix ? "Not yet. Tap to put it right." : c.message} onPress={!c.passed && fix ? () => go(fix) : undefined} />;
      })}
    </Card>
  );
}

function Form({ readiness }: { readiness: Readiness }) {
  const live = useGoLive();
  const [problem, setProblem] = useState<string | null>(null);
  const earliest = readiness.earliestDate ?? "";
  const latest = readiness.latestDate ?? "";
  const schema = useMemo(() => goLiveStep({ earliest, latest }), [earliest, latest]);
  const now = today();
  const { control, handleSubmit, setError } = useForm<{ goLiveDate: string; confirm: boolean }>({
    resolver: zodResolver(schema),
    defaultValues: { goLiveDate: now >= earliest && now <= latest ? now : "", confirm: false },
  });
  const submit = handleSubmit(async ({ goLiveDate }) => {
    setProblem(null);
    try {
      await live.mutateAsync(goLiveDate);
    } catch (e) {
      setProblem(applyApiError(e, setError, { TENANCY_GO_LIVE_DATE_INVALID: "goLiveDate" }));
    }
  });
  return (
    <StepScreen {...WORDS} problem={problem} button="Go live" busy={live.isPending} onContinue={() => void submit()}>
      <Callout tone="success">Every check has passed.</Callout>
      <DateField control={control} name="goLiveDate" label="First billing day" hint={`Between ${formatDate(earliest)} and ${formatDate(latest)}.`} />
      <Controller
        control={control}
        name="confirm"
        render={({ field, fieldState }) => (
          <Checkbox checked={field.value} onChange={field.onChange} error={fieldState.error?.message}>
            I&apos;ve checked the company, licences and books. Document numbers will start from 1 on this day.
          </Checkbox>
        )}
      />
      <Text variant="small" color="ink3">
        To bill, the medicines also need stock: enter a purchase, or import your opening stock.
      </Text>
    </StepScreen>
  );
}
