import { citySuggestions, isFullPin } from "@marunthagam/validation";
import { useEffect } from "react";
import { type UseFormReturn, useWatch } from "react-hook-form";
import { Callout, type SelectOption, Text } from "@/ui";
import { ChoiceField, TextField } from "./fields";
import { usePincode } from "./queries";

export type Address = { addressLine1: string; addressLine2?: string; pin: string; city: string; district?: string; stateCode: string };

/** An address whose PIN fills the district and state that are still empty, and offers the cities. It never changes what a person typed. */
export function AddressFields({ form, states, stateHint }: { form: UseFormReturn<Address>; states: readonly SelectOption[]; /** Set when the state is fixed by something else, which this says. */ stateHint?: string }) {
  const { control, getValues, setValue } = form;
  const [pin, stateCode] = useWatch({ control, name: ["pin", "stateCode"] });
  const lookup = usePincode(pin);
  const info = lookup.data;
  useEffect(() => {
    if (!info) return;
    if (!getValues("district") && info.district) setValue("district", info.district);
    if (!getValues("stateCode") && info.stateCode) setValue("stateCode", info.stateCode, { shouldValidate: true });
  }, [info, getValues, setValue]);
  const nameOf = (code: string | undefined) => states.find((s) => s.value === code)?.label ?? code ?? "";
  const cities = citySuggestions(info);
  return (
    <>
      <TextField control={control} name="addressLine1" label="Address line 1" autoComplete="address-line1" textContentType="streetAddressLine1" />
      <TextField control={control} name="addressLine2" label="Address line 2" optional autoComplete="address-line2" textContentType="streetAddressLine2" />
      <TextField control={control} name="pin" label="PIN code" keyboardType="number-pad" maxLength={6} autoComplete="postal-code" textContentType="postalCode" />
      {!isFullPin(pin) ? null : info ? (
        <Text variant="small" color="ink3">{`PIN ${info.pincode}: ${[info.district, nameOf(info.stateCode)].filter(Boolean).join(", ")}`}</Text>
      ) : lookup.isPending ? (
        <Text variant="small" color="ink3">{`Looking up PIN ${pin}…`}</Text>
      ) : (
        <Text variant="small" color="ink3">{`${lookup.isError ? "Couldn’t look up this PIN right now." : "We don’t know this PIN."} Type the city and district.`}</Text>
      )}
      <TextField control={control} name="city" label="City" hint={cities.length ? "Pick a post office or type the city." : undefined} suggestions={cities} autoCapitalize="words" />
      <TextField control={control} name="district" label="District" optional autoCapitalize="words" />
      {stateHint ? (
        <Text variant="small" color="ink3">{`State: ${nameOf(stateCode) || "not chosen"}. ${stateHint}`}</Text>
      ) : (
        <ChoiceField control={control} name="stateCode" label="State" options={states} placeholder="Choose the state" />
      )}
      {info?.stateCode && stateCode && info.stateCode !== stateCode ? <Callout tone="warning">{`PIN ${info.pincode} is in ${nameOf(info.stateCode)}, but the state chosen is ${nameOf(stateCode)}. Check both.`}</Callout> : null}
    </>
  );
}
