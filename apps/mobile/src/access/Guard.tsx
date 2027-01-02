import { router } from "expo-router";
import { problemMessage } from "@/api/problem";
import { Button, Empty, Header, Screen, Skeleton } from "@/ui";
import { accessTo } from "./menu";
import { useAccess } from "./queries";

const goHome = () => router.navigate("/home");

/** A plain message with a way back, in place of a screen. */
export function Message({ title, text }: { title: string; text: string }) {
  return (
    <Screen aboveBar header={<Header title={title} />}>
      <Empty title={text} action={<Button variant="outline" title="Go to Home" onPress={goHome} />} />
    </Screen>
  );
}

/**
 * Around every signed-in screen. A path this person may not open shows why, whether they came from the menu, a push or a link, and the
 * screen behind it is never drawn, so it asks the server for nothing.
 */
export function Guard({ path, children }: { path: string; children: React.ReactNode }) {
  const { known, error, has, edition, refetch } = useAccess();
  if (!known) {
    return (
      <Screen aboveBar>
        {error ? (
          <Empty title={problemMessage(error, "Couldn't load your menu.")} action={<Button variant="outline" title="Try again" onPress={() => void refetch()} />} />
        ) : (
          <>
            <Skeleton width="50%" height={28} />
            <Skeleton height={120} />
            <Skeleton height={120} />
          </>
        )}
      </Screen>
    );
  }
  const access = accessTo(path, has, edition);
  if (access === "denied") return <Message title="No access" text="You don't have permission to open this. Ask the business owner if you need it." />;
  if (access === "unknown") return <Message title="Not found" text="This page isn't in the app." />;
  return children;
}
