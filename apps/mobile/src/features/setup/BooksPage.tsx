import { zodResolver } from "@hookform/resolvers/zod";
import type { Books } from "@marunthagam/api-client";
import { formatDateLong, formatFinancialYear } from "@marunthagam/ui/format";
import { BOOKS_CODE_FIELDS, type BooksForm, booksStep, financialYearChoices, financialYearEnd } from "@marunthagam/validation";
import { useMemo, useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { applyApiError } from "@/api/problem";
import { Callout, Field, Select } from "@/ui";
import { DateField } from "./fields";
import { today } from "./LicencePage";
import { useBooks, useOptions, useSaveBooks } from "./queries";
import { StepScreen, useWay } from "./StepScreen";

const WORDS = { title: "Financial year", sub: "Bill numbers start again every financial year." };
const inWords = (start: string, end: string) => `${formatDateLong(start)} to ${formatDateLong(end)}`;

export function BooksPage() {
  const options = useOptions();
  const saved = useBooks();
  const month = options.data?.financialYearStartMonth;
  return month && saved.data !== undefined ? <Form month={month} saved={saved.data} /> : <StepScreen {...WORDS} wait={[options, saved]} onContinue={() => undefined} />;
}

function Form({ month, saved }: { month: number; saved: Books | null }) {
  const { next } = useWay();
  const save = useSaveBooks();
  const [problem, setProblem] = useState<string | null>(null);
  const schema = useMemo(() => booksStep(month), [month]);
  const starts = [...new Set([...financialYearChoices(today(), month), ...(saved?.financialYearStart ? [saved.financialYearStart] : [])])];
  const { control, handleSubmit, setValue, setError, formState } = useForm<BooksForm>({
    resolver: zodResolver(schema),
    defaultValues: { financialYearStart: saved?.financialYearStart ?? starts[0]!, booksStartDate: saved?.booksStartDate ?? starts[0]! },
  });
  const [year, from] = useWatch({ control, name: ["financialYearStart", "booksStartDate"] });
  const choose = (start: string) => {
    setValue("financialYearStart", start, { shouldValidate: true });
    if (from < start || from > financialYearEnd(start)) setValue("booksStartDate", start);
  };
  const submit = handleSubmit(async (values) => {
    setProblem(null);
    try {
      await save.mutateAsync(values);
      await next();
    } catch (e) {
      setProblem(applyApiError(e, setError, BOOKS_CODE_FIELDS));
    }
  });
  const end = financialYearEnd(year);
  return (
    <StepScreen {...WORDS} problem={problem} busy={save.isPending} onContinue={() => void submit()}>
      <Field label="Financial year" hint="A wrong financial year is the most common set-up mistake. Check the dates." error={formState.errors.financialYearStart?.message}>
        <Select value={year} onValueChange={choose} placeholder="Choose the year" options={starts.map((s) => ({ value: s, label: formatFinancialYear(s, financialYearEnd(s)), sub: inWords(s, financialYearEnd(s)) }))} />
      </Field>
      <DateField control={control} name="booksStartDate" label="Books start date" hint="The day your opening balances are counted from. Mid-year starts are fine." />
      {from >= year && from <= end ? <Callout>{`Your books will run from ${inWords(from, end)}.`}</Callout> : null}
      {end < today() ? <Callout tone="warning">This year is over. Today&apos;s bills need the current year, so choose that one to go live.</Callout> : null}
    </StepScreen>
  );
}
