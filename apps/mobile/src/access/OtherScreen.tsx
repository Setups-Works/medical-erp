import { useLocalSearchParams } from "expo-router";
import { Message } from "./Guard";
import { pathOf } from "./AppTabs";
import { entryOf } from "./menu";

/** A path without a screen of its own. The guard has already stopped paths this person may not open or that don't exist. */
export function OtherScreen() {
  const params = useLocalSearchParams();
  const entry = entryOf(pathOf({ name: "[...screen]", params }));
  return <Message title={entry?.label ?? "Not found"} text="This screen is not in the app yet. Use Marunthagam on the web for now." />;
}
