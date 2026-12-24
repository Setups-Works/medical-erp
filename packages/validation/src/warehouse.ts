import { z } from "zod";

const noControl = /^[^\p{Cc}]*$/u;

/**
 * Warehouse (MKT-06): mirrors WarehouseController and the warehouse constraints in marunthagam-api (V202612182000): code 1–30
 * letters, digits, hyphen, underscore or slash (stored upper-case), name 1–100. The branch is chosen on add and never
 * changes. Whether the code or name is already used in the branch is the API's answer (TENANCY_WAREHOUSE_*_TAKEN).
 */
export const warehouseForm = z.object({
  branchId: z.string().min(1, "Choose a branch."),
  code: z
    .string()
    .trim()
    .min(1, "Enter a code.")
    .max(30, "Use up to 30 characters.")
    .regex(/^[A-Za-z0-9/_-]+$/, "Use letters, digits, hyphen, underscore or slash."),
  name: z.string().trim().min(1, "Enter a name.").max(100, "Use up to 100 characters.").regex(noControl, "Remove special characters."),
  coldRoom: z.boolean(),
  active: z.boolean(),
});
export type WarehouseForm = z.infer<typeof warehouseForm>;

/** Sentinel the select uses for "no default": a form value can't be null in a select. */
export const NO_WAREHOUSE = "NONE";

/**
 * Warehouse settings (MKT-06, /admin/warehouses): a branch's default receiving and issuing warehouse, each optional.
 * Mirrors WarehouseSettingController; that the warehouse is active and belongs to the branch is the API's answer
 * (TENANCY_DEFAULT_WAREHOUSE_INVALID).
 */
export const warehouseSettingForm = z.object({
  defaultInWarehouseId: z.string().min(1, "Choose a warehouse or none."),
  defaultOutWarehouseId: z.string().min(1, "Choose a warehouse or none."),
});
export type WarehouseSettingForm = z.infer<typeof warehouseSettingForm>;
