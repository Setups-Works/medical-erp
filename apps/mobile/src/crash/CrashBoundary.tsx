import { Component, type ReactNode } from "react";
import { Button, Empty, Screen } from "@/ui";
import { reportCrash } from "./report";

type Props = { /** The menu's key of the screen. */ screen: string; aboveBar?: boolean; children: ReactNode };

/** Keeps a broken screen from closing the app: the person reads what to do and the bar below still works. */
export class CrashBoundary extends Component<Props, { broken: boolean }> {
  state = { broken: false };

  static getDerivedStateFromError() {
    return { broken: true };
  }

  componentDidCatch(error: unknown) {
    reportCrash(error, this.props.screen);
  }

  render() {
    if (!this.state.broken) return this.props.children;
    return (
      <Screen aboveBar={this.props.aboveBar}>
        <Empty title="Something went wrong on this screen. What you saved before is safe." action={<Button variant="outline" title="Try again" onPress={() => this.setState({ broken: false })} />} />
      </Screen>
    );
  }
}
