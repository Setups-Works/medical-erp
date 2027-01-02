import { zodResolver } from "@hookform/resolvers/zod";
import type { BusinessProfile, OnboardingOptions } from "@marunthagam/api-client";
import { businessStep, type BusinessStep } from "@marunthagam/validation";
import { useForm } from "react-hook-form";
import { useState } from "react";
import { applyApiError } from "@/api/problem";
import { ChoiceField, toOptions } from "./fields";
import { useBusiness, useOptions, useSaveBusiness } from "./queries";
import { StepScreen, useWay } from "./StepScreen";

const WORDS = { title: "Your business", sub: "What kind of pharmacy you run." };

export function BusinessPage() {
  const options = useOptions();
  const saved = useBusiness();
  return options.data && saved.data ? <Form options={options.data} saved={saved.data} /> : <StepScreen {...WORDS} wait={[options, saved]} onContinue={() => undefined} />;
}

function Form({ options, saved }: { options: OnboardingOptions; saved: BusinessProfile }) {
  const { next } = useWay();
  const save = useSaveBusiness();
  const [problem, setProblem] = useState<string | null>(null);
  const lists = options.lists ?? {};
  const { control, handleSubmit, setError } = useForm<BusinessStep>({
    resolver: zodResolver(businessStep),
    defaultValues: { businessType: saved.businessType ?? "", branchCount: saved.branchCount ?? "", catalogueSize: saved.catalogueSize ?? "", currentSoftware: saved.currentSoftware ?? "", language: saved.language ?? lists.language?.[0]?.code ?? "" },
  });
  const submit = handleSubmit(async (values) => {
    setProblem(null);
    try {
      await save.mutateAsync(values);
      await next();
    } catch (e) {
      setProblem(applyApiError(e, setError));
    }
  });
  return (
    <StepScreen {...WORDS} problem={problem} busy={save.isPending} onContinue={() => void submit()}>
      <ChoiceField control={control} name="businessType" label="Type of business" hint="Decides which licences and screens you need." options={toOptions(lists.business_type)} placeholder="Choose the type" />
      <ChoiceField control={control} name="branchCount" label="How many shops?" options={toOptions(lists.branch_count)} placeholder="Choose how many" />
      <ChoiceField control={control} name="catalogueSize" label="Roughly how many medicines do you stock?" hint="With many medicines, importing is faster than typing." options={toOptions(lists.catalogue_size)} placeholder="Choose roughly how many" />
      <ChoiceField control={control} name="currentSoftware" label="Software you use today" options={toOptions(lists.current_software)} placeholder="Choose what you use" />
      <ChoiceField control={control} name="language" label="Language" options={toOptions(lists.language)} placeholder="Choose a language" />
    </StepScreen>
  );
}
