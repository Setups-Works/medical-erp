import { isApiError, type MedicineReferenceProduct } from "@marunthagam/api-client";
import { mrpHint } from "@marunthagam/ui/format";
import { REFERENCE_MIN, REFERENCE_PAUSE_MS, referenceQuery } from "@marunthagam/validation";
import { useEffect, useState } from "react";
import { View } from "react-native";
import { problemMessage } from "@/api/problem";
import { Callout, Card, Field, Input, ListRow, Text } from "@/ui";
import { useReferenceProduct, useReferenceSearch } from "./queries";

function usePaused(value: string) {
  const [paused, setPaused] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setPaused(value), REFERENCE_PAUSE_MS);
    return () => clearTimeout(timer);
  }, [value]);
  return paused;
}

type Props = { value: string; onChange: (value: string) => void; onBlur?: () => void; error?: string; /** Fill the form from it. */ onPick: (product: MedicineReferenceProduct) => void };

/**
 * The medicine's name, searched in the Indian medicine reference while it is typed, as on the web. What is typed is the name; a match
 * that is tapped fills the rest. Without the reference the form works by hand.
 */
export function ReferenceName({ value, onChange, onBlur, error, onPick }: Props) {
  const [settled, setSettled] = useState<string | null>(null); // The picked name is not searched again.
  const text = settled === value ? "" : referenceQuery(value);
  const q = usePaused(text);
  const search = useReferenceSearch(q);
  const product = useReferenceProduct();
  const typedEnough = text.length >= REFERENCE_MIN;
  const waiting = typedEnough && (q !== text || search.isFetching);
  const hits = search.data?.hits ?? [];
  const notes = search.data?.notes;
  const down = isApiError(search.error) && (search.error.status === 503 || search.error.status === 429);
  const pick = (productId: string) =>
    product.mutate(productId, {
      onSuccess: (p) => {
        setSettled(p.name?.trim() ?? null);
        onPick(p);
      },
    });
  const corrected = notes?.fuzzy ? `Spelling corrected${notes.searchedAs ? ` to ${notes.searchedAs}` : ""}.` : null;
  return (
    <View style={{ gap: 8 }}>
      <Field label="Medicine name" hint="Type to search, then tap your medicine to fill the rest." error={error}>
        <Input
          value={value}
          onChangeText={(next) => {
            setSettled(null);
            onChange(next);
          }}
          onBlur={onBlur}
          autoCapitalize="words"
          autoCorrect={false}
        />
      </Field>
      {product.isError ? <Callout tone="critical">{problemMessage(product.error, "Couldn't load that medicine.")}</Callout> : null}
      {!typedEnough ? null : search.isError && !waiting ? (
        <Callout>{down ? problemMessage(search.error, "The medicine reference isn't available now. Enter the details by hand.") : "Couldn't search the reference. You can still enter the details by hand."}</Callout>
      ) : hits.length ? (
        <>
          {corrected ? <Text variant="small" color="ink3">{corrected}</Text> : null}
          <Card list>
            {hits.map((h) => (
              <ListRow
                key={h.productId}
                title={h.name ?? ""}
                sub={[h.composition, h.packaging, h.manufacturer].filter(Boolean).join(" · ")}
                right={mrpHint(h.mrp) ? <Text variant="small" color="ink3">{`MRP ${mrpHint(h.mrp)}`}</Text> : <></>}
                onPress={product.isPending || !h.productId ? undefined : () => pick(h.productId!)}
              />
            ))}
          </Card>
        </>
      ) : (
        <Text variant="small" color="ink3">{waiting ? "Searching…" : "No match in the reference. Keep typing the name and fill the rest by hand."}</Text>
      )}
    </View>
  );
}
