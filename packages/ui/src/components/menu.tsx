"use client";

import * as M from "@radix-ui/react-dropdown-menu";
import { forwardRef } from "react";
import { cn } from "../cn";

export const Menu = M.Root;
export const MenuTrigger = M.Trigger;
export const MenuGroup = M.Group;

/** Action menu (the "⋯" on a row, the user menu): raised layer, arrow keys move, type-ahead, Enter picks, Esc closes. */
export const MenuContent = forwardRef<HTMLDivElement, M.DropdownMenuContentProps>(function MenuContent({ className, sideOffset = 6, align = "end", ...props }, ref) {
  return (
    <M.Portal>
      <M.Content ref={ref} sideOffset={sideOffset} align={align} className={cn("z-50 min-w-[180px] rounded-card bg-raised p-1.5 text-[13.5px] text-ink shadow-pop outline-none", className)} {...props} />
    </M.Portal>
  );
});

export const MenuItem = forwardRef<HTMLDivElement, M.DropdownMenuItemProps & { tone?: "default" | "critical" }>(function MenuItem({ className, tone = "default", ...props }, ref) {
  return (
    <M.Item
      ref={ref}
      className={cn(
        "flex h-8 cursor-default items-center gap-2 rounded-ctl px-2.5 outline-none select-none data-[disabled]:opacity-45 data-[highlighted]:bg-hover pointer-coarse:h-10",
        tone === "critical" && "text-critical",
        className,
      )}
      {...props}
    />
  );
});

export const MenuLabel = forwardRef<HTMLDivElement, M.DropdownMenuLabelProps>(function MenuLabel({ className, ...props }, ref) {
  return <M.Label ref={ref} className={cn("px-2.5 py-1.5 text-[12px] text-ink-3", className)} {...props} />;
});

export const MenuSeparator = forwardRef<HTMLDivElement, M.DropdownMenuSeparatorProps>(function MenuSeparator({ className, ...props }, ref) {
  return <M.Separator ref={ref} className={cn("-mx-1.5 my-1.5 h-px bg-line", className)} {...props} />;
});
