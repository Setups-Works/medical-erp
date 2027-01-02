import { type Href, router } from "expo-router";
import { Badge, ListRow } from "@/ui";
import type { MenuEntry } from "./menu";

export const EntryRow = ({ entry }: { entry: MenuEntry }) => <ListRow icon={entry.icon} title={entry.label} badge={entry.built ? undefined : <Badge>Soon</Badge>} onPress={() => router.navigate(entry.route as Href)} />;
