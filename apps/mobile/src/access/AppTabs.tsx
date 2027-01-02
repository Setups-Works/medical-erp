import { type Href, router } from "expo-router";
import { Tabs } from "expo-router/js-tabs";
import { useOutbox } from "@/offline/outbox";
import { CrashBoundary } from "@/crash/CrashBoundary";
import { type BarItem, BottomBar } from "@/ui";
import { Guard } from "./Guard";
import { entryOf, SCREENS } from "./menu";
import { useAccess } from "./queries";

const HOME: BarItem = { key: "home", label: "Home", icon: "layout-dashboard" };
const MORE: BarItem = { key: "more", label: "More", icon: "menu" };

/** Every signed-in screen, above the bar. A screen keeps its place when the person looks at another one and comes back. */
export function AppTabs() {
  return (
    <Tabs
      backBehavior="history"
      screenOptions={{ headerShown: false }}
      screenLayout={({ route, children }) => (
        <CrashBoundary screen={entryOf(pathOf(route))?.key ?? route.name} aboveBar>
          <Guard path={pathOf(route)}>{children}</Guard>
        </CrashBoundary>
      )}
      tabBar={({ state }) => <Bar path={pathOf(state.routes[state.index]!)} />}
    >
      {SCREENS.map((name) => (
        <Tabs.Screen key={name} name={name} />
      ))}
    </Tabs>
  );
}

/** The router names a screen after its file. A path without a file has its parts in `screen`. */
export function pathOf({ name, params }: { name: string; params?: object }): string {
  if (name === "index") return "/";
  if (name !== "[...screen]") return `/${name.replace(/\/index$/, "")}`;
  const parts: unknown = params && "screen" in params ? params.screen : undefined;
  return `/${Array.isArray(parts) ? parts.join("/") : String(parts ?? "")}`;
}

function Bar({ path }: { path: string }) {
  const { known, menu } = useAccess();
  const more = { ...MORE, attention: useOutbox().entries.some((e) => e.problem) };
  const items = known ? [HOME, ...menu.bar, more] : [HOME, more];
  const entry = entryOf(path);
  const key = path === "/" || path === "/home" || entry?.fromHome ? HOME.key : (entry?.key ?? MORE.key);
  // Opened from More, so More stays lit.
  const active = items.some((i) => i.key === key) ? key : MORE.key;
  const open = (to: string) => router.navigate((menu.bar.find((e) => e.key === to)?.route ?? `/${to}`) as Href);
  return <BottomBar items={items} active={active} onSelect={open} />;
}
