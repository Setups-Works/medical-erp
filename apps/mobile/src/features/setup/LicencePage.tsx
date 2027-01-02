import { zodResolver } from "@hookform/resolvers/zod";
import type { Licences, OnboardingOptions } from "@marunthagam/api-client";
import { isoDateInZone } from "@marunthagam/ui/format";
import { LICENCE_COPY, LICENCE_FIELD, LICENCE_KINDS, type LicenceKind, type LicencesForm, licencesStep, toLicencesRequest } from "@marunthagam/validation";
import { useMemo, useState } from "react";
import { useForm } from "react-hook-form";
import { applyApiError } from "@/api/problem";
import { PhotoSheet } from "@/devices/PhotoSheet";
import type { PhoneFile } from "@/devices/upload";
import { Button, Card, Section, Text } from "@/ui";
import { ChoiceField, DateField, TextField } from "./fields";
import { useLicences, useOptions, useSaveLicences } from "./queries";
import { StepScreen, useWay } from "./StepScreen";

const WORDS = { title: "Your drug licence", sub: "It is printed on every bill." };
export const today = () => isoDateInZone("Asia/Kolkata");

export function LicencePage() {
  const options = useOptions();
  const saved = useLicences();
  return options.data && saved.data ? <Form options={options.data} saved={saved.data} /> : <StepScreen {...WORDS} wait={[options, saved]} onContinue={() => undefined} />;
}

function Form({ options, saved }: { options: OnboardingOptions; saved: Licences }) {
  const { next } = useWay();
  const save = useSaveLicences();
  const [problem, setProblem] = useState<string | null>(null);
  const [photos, setPhotos] = useState<Partial<Record<LicenceKind, PhoneFile>>>({});
  const [photoOf, setPhotoOf] = useState<LicenceKind | null>(null);
  const required = useMemo<readonly LicenceKind[]>(() => saved.required ?? [], [saved.required]);
  const held = saved.licences ?? {};
  const [more, setMore] = useState(() => LICENCE_KINDS.some((k) => held[k] && !required.includes(k)));
  const schema = useMemo(() => licencesStep(required, today()), [required]);
  const entry = (kind: LicenceKind) => ({ number: held[kind]?.number ?? "", validTo: held[kind]?.validTo ?? "" });
  const { control, handleSubmit, setError } = useForm<LicencesForm>({
    resolver: zodResolver(schema),
    defaultValues: {
      drugRetail: entry("DRUG_RETAIL"),
      drugWholesale: entry("DRUG_WHOLESALE"),
      fssai: entry("FSSAI"),
      narcotic: entry("NARCOTIC"),
      pharmacistName: saved.pharmacistName ?? "",
      pharmacistRegNo: saved.pharmacistRegNo ?? "",
      pharmacistCouncilState: saved.pharmacistCouncilState ?? "",
    },
  });
  const submit = handleSubmit(async (values) => {
    setProblem(null);
    const body = toLicencesRequest(values);
    // A photo of a licence that was emptied again has nothing to belong to.
    const wanted = Object.fromEntries(Object.entries(photos).filter(([kind]) => body[LICENCE_FIELD[kind as LicenceKind]]));
    try {
      await save.mutateAsync({ body, photos: wanted });
      await next();
    } catch (e) {
      setProblem(applyApiError(e, setError));
    }
  });
  const shown = LICENCE_KINDS.filter((k) => required.includes(k) || (more && !k.startsWith("DRUG_")) || (held[k] && more)).sort((a, b) => Number(required.includes(b)) - Number(required.includes(a)));
  return (
    <StepScreen {...WORDS} problem={problem} busy={save.isPending} onContinue={() => void submit()}>
      {shown.map((kind) => {
        const field = LICENCE_FIELD[kind];
        const has = photos[kind] ? "Photo added. It is sent when you continue." : saved.scanned?.includes(kind) ? "A photo is saved with this licence." : null;
        return (
          <Section key={kind} title={LICENCE_COPY[kind].title} right={required.includes(kind) ? undefined : "Optional"}>
            <Card style={{ gap: 12 }}>
              <TextField control={control} name={`${field}.number`} label="Licence number" autoCapitalize="characters" autoCorrect={false} />
              <DateField control={control} name={`${field}.validTo`} label="Valid to" />
              {has ? <Text variant="small" color="ink3">{has}</Text> : null}
              <Button variant="outline" icon="camera" title={has ? "Change the photo" : "Add a photo"} label={`${has ? "Change" : "Add"} the photo: ${LICENCE_COPY[kind].title}`} onPress={() => setPhotoOf(kind)} />
            </Card>
          </Section>
        );
      })}
      {more ? null : <Button variant="ghost" icon="plus" title="Add an FSSAI or narcotic licence" onPress={() => setMore(true)} />}
      <Text variant="small" color="ink3">
        We&apos;ll remind you 30, 15 and 7 days before a licence expires.
      </Text>
      <Section title="Pharmacist in charge">
        <TextField control={control} name="pharmacistName" label="Name" hint="Printed on bills where the law requires it." autoCapitalize="words" />
        <TextField control={control} name="pharmacistRegNo" label="Registration number" autoCapitalize="characters" autoCorrect={false} />
        <ChoiceField control={control} name="pharmacistCouncilState" label="State pharmacy council" options={(options.states ?? []).map((s) => ({ value: s.code ?? "", label: s.name ?? "" }))} placeholder="Choose the state" />
      </Section>
      <PhotoSheet open={photoOf !== null} onClose={() => setPhotoOf(null)} title="Photo of the licence" name="licence" onPhoto={(file) => photoOf && setPhotos({ ...photos, [photoOf]: file })} />
    </StepScreen>
  );
}
