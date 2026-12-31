"use client";

import { Button, Icon } from "@marunthagam/ui";
import { withShortcut } from "@/config/shortcuts";
import { useTheme } from "@/hooks/useTheme";

/** Light / Dark switch: at the foot of the sidebar, and in the top bar on a phone. */
export function ThemeButton() {
  const { scheme, toggle } = useTheme();
  const label = scheme === "dark" ? "Switch to light" : "Switch to dark";
  return (
    <Button variant="ghost" size="icon" className="text-ink-4" onClick={toggle} aria-label={label} title={withShortcut(label, "global.light-dark-theme")}>
      <Icon name={scheme === "dark" ? "sun" : "moon"} />
    </Button>
  );
}
