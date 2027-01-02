import type { Checklist } from "@marunthagam/api-client";
import { formatDate } from "@marunthagam/ui/format";
import { useQueryClient } from "@tanstack/react-query";
import { router } from "expo-router";
import { useEffect, useMemo, useState } from "react";
import { problemMessage } from "@/api/problem";
import { Button, Callout, Header, Screen, Skeleton } from "@/ui";
import { AccountPage } from "./AccountPage";
import { BooksPage } from "./BooksPage";
import { BranchPage } from "./BranchPage";
import { BusinessPage } from "./BusinessPage";
import { CompanyPage } from "./CompanyPage";
import { GoLivePage } from "./GoLivePage";
import { LicencePage } from "./LicencePage";
import { MedicinesPage } from "./MedicinesPage";
import { PreferencesPage } from "./PreferencesPage";
import { useChecklist } from "./queries";
import { type Way, WayProvider } from "./StepScreen";
import { firstPage, nextPage, type Page, pageBefore, startWith } from "./steps";

const SCREEN: Record<Page, React.ComponentType> = {
  ACCOUNT: AccountPage,
  BUSINESS: BusinessPage,
  COMPANY: CompanyPage,
  LICENCES: LicencePage,
  BRANCHES: BranchPage,
  BOOKS: BooksPage,
  CONFIGURATION: PreferencesPage,
  DATA: MedicinesPage,
  GO_LIVE: GoLivePage,
};
const TITLE = "Set up my shop";
const leave = () => router.navigate("/home");

/** From a new account to a shop that can bill, without a computer. Every page is saved on the server, so it goes on where it stopped. */
export function SetupScreen() {
  const checklist = useChecklist();
  useEffect(() => startWith("/home"), []);
  if (checklist.data?.live) {
    return (
      <Screen aboveBar header={<Header title={TITLE} onBack={leave} />} footer={<Button size="lg" block title="Go to Home" onPress={leave} />}>
        <Callout tone="success" title="Your shop is live">{`Your first billing day is ${formatDate(checklist.data.goLiveDate)}. Change these details in Settings on the web.`}</Callout>
      </Screen>
    );
  }
  if (checklist.data) return <Pages checklist={checklist.data} />;
  return (
    <Screen aboveBar header={<Header title={TITLE} onBack={leave} />}>
      {checklist.isError ? (
        <>
          <Callout tone="critical">{problemMessage(checklist.error, "Couldn't load your set-up.")}</Callout>
          <Button variant="outline" title="Try again" loading={checklist.isFetching} onPress={() => void checklist.refetch()} />
        </>
      ) : (
        [0, 1, 2].map((i) => <Skeleton key={i} height={64} />)
      )}
    </Screen>
  );
}

function Pages({ checklist }: { checklist: Checklist }) {
  const qc = useQueryClient();
  const [page, go] = useState(() => firstPage(checklist));
  const way = useMemo<Way>(() => {
    const before = pageBefore(page);
    return {
      page,
      checklist,
      go,
      // The newest list: this one is from before the page was saved.
      next: async () => go(nextPage(page, qc.getQueryData<Checklist>(["onboarding"]) ?? checklist)),
      back: () => (before ? go(before) : leave()),
    };
  }, [page, checklist, qc]);
  const Shown = SCREEN[page];
  return (
    <WayProvider value={way}>
      <Shown key={page} />
    </WayProvider>
  );
}
