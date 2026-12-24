/**
 * Unit conversions (CAT-17, /masters/units/conversions). Mirrors UnitConversionController / UnitConversionService and the
 * `unit_conversion` table in marunthagam-api: one larger unit holds `factor` of a smaller one; the factor is above 1, up to 11 whole
 * digits and 3 decimals (a quantity, numeric(14,3)), sent as text so no precision is lost. Same words as the API.
 */
import { z } from "zod";

export const CONVERSION_FACTOR_MESSAGE = "Enter a number above 1, with up to 3 decimals.";

/** The factor as typed: text with up to 11 whole digits and 3 decimals, above 1. */
export const conversionFactor = z
  .string()
  .trim()
  .regex(/^\d{1,11}(\.\d{1,3})?$/, CONVERSION_FACTOR_MESSAGE)
  .refine((v) => Number(v) > 1, CONVERSION_FACTOR_MESSAGE);

export const unitConversionCreate = z
  .object({
    fromUnitId: z.string().min(1, "Choose the larger unit."),
    toUnitId: z.string().min(1, "Choose the smaller unit."),
    factor: conversionFactor,
  })
  .refine((v) => v.fromUnitId === "" || v.fromUnitId !== v.toUnitId, { path: ["toUnitId"], message: "Choose two different units." });
export type UnitConversionCreateForm = z.input<typeof unitConversionCreate>;
export type UnitConversionCreate = z.infer<typeof unitConversionCreate>;

export const unitConversionFactorEdit = z.object({ factor: conversionFactor });
export type UnitConversionFactorForm = z.input<typeof unitConversionFactorEdit>;
export type UnitConversionFactor = z.infer<typeof unitConversionFactorEdit>;
