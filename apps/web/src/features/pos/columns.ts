import type { PosLineColumn } from "@marunthagam/validation";

export const POS_COLUMN_OPTIONS: { value: PosLineColumn; label: string }[] = [
  { value: "MANUFACTURER", label: "Manufacturer" },
  { value: "HSN", label: "HSN" },
  { value: "SCHEDULE", label: "Schedule badge" },
  { value: "MRP", label: "MRP" },
  { value: "DISCOUNT", label: "Discount % and ₹" },
  { value: "TAXABLE", label: "Taxable value" },
  { value: "GST", label: "GST % and ₹" },
];
