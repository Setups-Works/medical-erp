/**
 * A drawer or dialog opens with the cursor in its first field, not on the close button, so it can be filled without a
 * mouse. One with no field (a confirmation) keeps the Radix default.
 */
export function focusFirstField(event: Event) {
  const content = event.currentTarget as HTMLElement | null;
  const field = content?.querySelector<HTMLElement>("input:not([type=hidden]):not([type=file]):not([disabled]):not([readonly]), textarea:not([disabled]), [role=combobox]:not([disabled])");
  if (!field) return;
  event.preventDefault();
  field.focus();
}
