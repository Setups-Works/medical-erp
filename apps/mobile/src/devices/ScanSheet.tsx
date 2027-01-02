import { type Scanned, barcodeProblem, createScanGate, parseScan } from "@marunthagam/validation";
import { type BarcodeType, CameraView, useCameraPermissions } from "expo-camera";
import { useEffect, useRef, useState } from "react";
import { AppState, Linking, StyleSheet, Vibration, View } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Button, Callout, Field, Input, Sheet } from "@/ui";

/** What is printed on packs, shelves and our own labels. Fewer kinds are read faster. */
const KINDS: BarcodeType[] = ["ean13", "ean8", "upc_a", "upc_e", "code128", "itf14", "qr", "datamatrix"];

type Props = {
  open: boolean;
  onClose: () => void;
  title?: string;
  /**
   * What was scanned or typed: the codes to look up, best first, and the batch and expiry month when the pack says them. Return what
   * went wrong ("No medicine has this code.") to keep the sheet open and show it. Otherwise the sheet closes, unless `many`.
   */
  onCode: (scanned: Scanned) => void | string | Promise<void | string>;
  /** Keep scanning, such as for a stock count. Each pack counts once until it leaves the picture. */
  many?: boolean;
};

/** Scan with the camera or type the code. Typing always works: without a camera, without permission, with a torn label. */
export function ScanSheet({ open, onClose, title = "Scan a pack", onCode, many }: Props) {
  return (
    <Sheet open={open} onClose={onClose} title={title}>
      {open ? <Scanner onClose={onClose} onCode={onCode} many={many} /> : null}
    </Sheet>
  );
}

function Scanner({ onClose, onCode, many }: Pick<Props, "onClose" | "onCode" | "many">) {
  const { colors } = useTheme();
  const [permission, ask, check] = useCameraPermissions();
  const [front, setFront] = useState(AppState.currentState !== "background");
  const [torch, setTorch] = useState(false);
  const [broken, setBroken] = useState(false);
  const [text, setText] = useState("");
  const [problem, setProblem] = useState("");
  const [typed, setTyped] = useState("");
  const gate = useRef(createScanGate());
  const busy = useRef(false);

  useEffect(() => {
    // Back from the phone's settings: the answer may have changed. In the background the camera is given up.
    const app = AppState.addEventListener("change", (next) => {
      setFront(next === "active");
      if (next === "active") void check();
    });
    return () => app.remove();
  }, [check]);

  const take = async (raw: string) => {
    const scanned = parseScan(raw);
    if (!scanned || busy.current) return;
    busy.current = true;
    try {
      const wrong = await onCode(scanned);
      setProblem(wrong || "");
      if (wrong) return;
      setText("");
      if (!many) onClose();
    } catch {
      setProblem("Couldn't look up that code. Try again.");
    } finally {
      busy.current = false;
    }
  };

  const seen = (raw: string) => {
    if (busy.current || !gate.current(raw, Date.now())) return;
    Vibration.vibrate(60);
    setTyped("");
    void take(raw);
  };

  const use = () => {
    // A whole GS1 text pasted in is fine too; a plain code has to be one the product accepts.
    const scanned = parseScan(text);
    const wrong = scanned?.batchNo || scanned?.expiryMonth ? null : barcodeProblem(scanned?.codes[0] ?? "");
    setTyped(wrong ?? "");
    if (!wrong) void take(text);
  };

  const camera = permission?.granted && !broken;
  return (
    <>
      {permission && !permission.granted ? (
        permission.canAskAgain ? (
          <>
            <Callout>The camera reads the code on the pack. No picture is taken or kept.</Callout>
            <Button block icon="scan" title="Use the camera" onPress={() => void ask()} />
          </>
        ) : (
          <>
            <Callout tone="warning">Marunthagam may not use the camera. Allow it in the phone&apos;s settings, or type the code below.</Callout>
            <Button block variant="outline" title="Open settings" onPress={() => void Linking.openSettings()} />
          </>
        )
      ) : null}
      {broken ? <Callout tone="warning">The camera doesn&apos;t work right now. Type the code below.</Callout> : null}
      {camera ? (
        <>
          <View style={[styles.frame, { backgroundColor: colors.sunken }]} accessible accessibilityLabel="Camera. Hold it over the code on the pack.">
            {front ? (
              <CameraView
                style={StyleSheet.absoluteFill}
                facing="back"
                enableTorch={torch}
                barcodeScannerSettings={{ barcodeTypes: KINDS }}
                onBarcodeScanned={({ data }) => seen(data)}
                onMountError={() => setBroken(true)}
              />
            ) : null}
          </View>
          <Button block variant="outline" title={torch ? "Turn the torch off" : "Turn the torch on"} onPress={() => setTorch(!torch)} />
        </>
      ) : null}
      {problem ? <Callout tone="warning">{problem}</Callout> : null}
      <Field label="Or type the code" error={typed}>
        <Input value={text} onChangeText={setText} autoCapitalize="characters" autoCorrect={false} returnKeyType="done" onSubmitEditing={use} />
      </Field>
      <Button block variant={camera ? "outline" : "default"} title="Use this code" onPress={use} />
    </>
  );
}

const styles = StyleSheet.create({
  frame: { height: 240, borderRadius: radii.card, overflow: "hidden" },
});
