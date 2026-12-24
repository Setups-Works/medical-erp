import Link from "next/link";
import { cn } from "@/lib/cn";

const base =
  "inline-flex select-none min-h-12 items-center justify-center gap-2 rounded-full px-6 text-[16px] font-medium whitespace-nowrap transition-[background-color,color,box-shadow,transform] duration-200 active:scale-[0.97] disabled:pointer-events-none disabled:opacity-45";

const variants = {
  primary: "bg-green text-paper hover:bg-green-deep",
  outline: "text-ink shadow-[inset_0_0_0_1.5px_var(--color-line)] hover:shadow-[inset_0_0_0_1.5px_var(--color-ink)]",
  mint: "bg-mint text-green-deep hover:bg-paper",
  ghostDark: "text-paper shadow-[inset_0_0_0_1.5px_#ffffff40] hover:shadow-[inset_0_0_0_1.5px_#ffffff]",
};

type Look = { variant?: keyof typeof variants; className?: string };

export function ButtonLink({ variant = "primary", className, ...props }: Look & React.ComponentProps<typeof Link>) {
  return <Link className={cn(base, variants[variant], className)} {...props} />;
}

export function Button({ variant = "primary", className, type = "button", ...props }: Look & React.ComponentProps<"button">) {
  return <button type={type} className={cn(base, variants[variant], className)} {...props} />;
}
