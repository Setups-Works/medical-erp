import { useLocalSearchParams } from "expo-router";
import { RequestScreen } from "@/features/approvals/RequestScreen";

export default function Request() {
  const { id } = useLocalSearchParams<{ id: string }>();
  // Another request starts afresh: the router keeps the screen.
  return <RequestScreen key={id} id={id} />;
}
