import { Button } from "./Button";
import { Sheet } from "./Sheet";

/** Asks before something that can't be undone with a tap. The action's own words are on the button, never "OK". */
export function ConfirmSheet({ open, onClose, title, description, action, onConfirm }: { open: boolean; onClose: () => void; title: string; description: string; action: string; onConfirm: () => void }) {
  const confirm = () => {
    onClose();
    onConfirm();
  };
  return (
    <Sheet open={open} onClose={onClose} title={title} description={description}>
      <Button block variant="destructive" title={action} onPress={confirm} />
      <Button block variant="outline" title="Cancel" onPress={onClose} />
    </Sheet>
  );
}
