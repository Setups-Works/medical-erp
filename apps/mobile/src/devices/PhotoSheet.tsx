import { CameraView, useCameraPermissions } from "expo-camera";
import { useRef, useState } from "react";
import { StyleSheet, View } from "react-native";
import { useTheme } from "@/theme/ThemeProvider";
import { radii } from "@/theme/tokens";
import { Button, Callout, Sheet } from "@/ui";
import { CameraPermission } from "./CameraPermission";
import { type PhoneFile, phoneFile, pickFile } from "./upload";

/** Small enough to send on a slow line, sharp enough to read a licence. */
const QUALITY = 0.5;
const KINDS = ["image/jpeg", "image/png", "application/pdf"];

type Props = { open: boolean; onClose: () => void; title: string; /** The file's name on the server, without its ending. */ name: string; onPhoto: (file: PhoneFile) => void };

/** Take a photo of a paper, or choose a photo or PDF that is already on the phone. */
export function PhotoSheet({ open, onClose, title, ...rest }: Props) {
  return (
    <Sheet open={open} onClose={onClose} title={title}>
      {open ? <Camera onClose={onClose} {...rest} /> : null}
    </Sheet>
  );
}

function Camera({ onClose, name, onPhoto }: Omit<Props, "open" | "title">) {
  const { colors } = useTheme();
  const [permission, ask] = useCameraPermissions();
  const camera = useRef<CameraView>(null);
  const [ready, setReady] = useState(false);
  const [broken, setBroken] = useState(false);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState("");

  const get = async (from: () => Promise<PhoneFile | null>, wrong: string) => {
    setBusy(true);
    setProblem("");
    try {
      const file = await from();
      if (!file) return;
      onPhoto(file);
      onClose();
    } catch {
      setProblem(wrong);
    } finally {
      setBusy(false);
    }
  };
  const take = () =>
    get(async () => {
      const picture = await camera.current?.takePictureAsync({ quality: QUALITY });
      return picture ? phoneFile(picture.uri, "image/jpeg", `${name}.jpg`) : null;
    }, "Couldn't take the photo. Try again.");

  const on = permission?.granted && !broken;
  return (
    <>
      <CameraPermission permission={permission} ask={ask} why="The camera takes one photo of the paper." otherwise="choose a file below" icon="camera" />
      {broken ? <Callout tone="warning">The camera doesn&apos;t work right now. Choose a file below.</Callout> : null}
      {on ? (
        <>
          <View style={[styles.frame, { backgroundColor: colors.sunken }]} accessible accessibilityLabel="Camera. Hold it over the whole paper.">
            <CameraView ref={camera} style={StyleSheet.absoluteFill} facing="back" onCameraReady={() => setReady(true)} onMountError={() => setBroken(true)} />
          </View>
          <Button block icon="camera" title="Take the photo" disabled={!ready} loading={busy} onPress={() => void take()} />
        </>
      ) : null}
      {problem ? <Callout tone="critical">{problem}</Callout> : null}
      <Button block variant="outline" icon="file" title="Choose a photo or PDF" disabled={busy} onPress={() => void get(() => pickFile(KINDS), "Couldn't open that file. Choose another one.")} />
    </>
  );
}

const styles = StyleSheet.create({
  frame: { height: 320, borderRadius: radii.card, overflow: "hidden" },
});
