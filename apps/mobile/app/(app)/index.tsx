import { Redirect } from "expo-router";
import { startPage } from "@/features/setup/steps";

export default function Start() {
  return <Redirect href={startPage()} />;
}
