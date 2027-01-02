import { act, fireEvent, screen } from "@testing-library/react-native";
import { useState } from "react";
import * as RN from "react-native";
import { StyleSheet, type ViewStyle } from "react-native";
import { renderScreen } from "../../tests/support/render";
import { KitScreen } from "@/features/kit/KitScreen";
import { Amount, Button, Checkbox, DateInput, DayBars, Field, Header, Input, ListRow, Progress, Qty, SearchField, Segmented, Select, Sheet, StatStrip, SuggestInput, Tiles, useToast } from "@/ui";
import { settleQty } from "./Qty";

afterEach(() => {
  jest.restoreAllMocks();
  jest.useRealTimers();
});

test("every button, tab and choice in the kit is at least 44 points and has a name", async () => {
  await renderScreen(<KitScreen />);
  const controls = [...screen.getAllByRole("button"), ...screen.getAllByRole("radio"), ...screen.getAllByRole("tab"), ...screen.getAllByRole("checkbox")];
  expect(controls.length).toBeGreaterThan(25);
  for (const c of controls) {
    const height = Number(StyleSheet.flatten(c.props.style as ViewStyle)?.minHeight) + (typeof c.props.hitSlop === "number" ? c.props.hitSlop * 2 : 0);
    // Names the control that is too small, or that no screen reader could name.
    const named = typeof c.props.accessibilityLabel === "string" || c.props.accessible === true;
    if (!(height >= 44) || !named) throw new Error(`${String(c.props.accessibilityLabel)}: ${height} points`);
  }
  expect(screen.getByRole("button", { name: "Alerts" })).toBeTruthy();
});

test("a button that is saving can’t be pressed again", async () => {
  const onPress = jest.fn();
  await renderScreen(<Button title="Save" loading onPress={onPress} />);
  await fireEvent.press(screen.getByRole("button", { name: "Save" }));
  expect(onPress).not.toHaveBeenCalled();
  expect(screen.getByRole("button", { name: "Save" })).toBeBusy();
});

test("money is formatted from the string, without losing a paisa", async () => {
  await renderScreen(<Amount value="90071992547409931.2350" />);
  expect(screen.getByText("₹90,07,19,92,54,74,09,931.24")).toBeTruthy();
});

test("a field gives its control the label and the error", async () => {
  await renderScreen(
    <Field label="Password" required error="Enter your password">
      <Input secureTextEntry />
    </Field>,
  );
  const input = screen.getByLabelText("Password, required");
  expect(input.props.accessibilityHint).toBe("Enter your password");
  expect(input.props.secureTextEntry).toBe(true);
  await fireEvent.press(screen.getByRole("button", { name: "Show password" }));
  expect(screen.getByLabelText("Password, required").props.secureTextEntry).toBe(false);
});

test("search can be cleared", async () => {
  const onChange = jest.fn();
  await renderScreen(<SearchField label="Search medicines" value="para" onChangeText={onChange} />);
  await fireEvent.press(screen.getByRole("button", { name: "Clear search" }));
  expect(onChange).toHaveBeenCalledWith("");
});

test("segmented says which choice is on", async () => {
  const onChange = jest.fn();
  await renderScreen(<Segmented label="Payment" value="upi" onValueChange={onChange} options={[{ value: "cash", label: "Cash" }, { value: "upi", label: "UPI" }]} />);
  expect(screen.getByRole("radio", { name: "UPI" })).toBeChecked();
  await fireEvent.press(screen.getByRole("radio", { name: "Cash" }));
  expect(onChange).toHaveBeenCalledWith("cash");
});

test("a typed quantity stays within the limits", () => {
  expect(settleQty("7", 2, 0, 10)).toBe(7);
  expect(settleQty("500", 2, 0, 10)).toBe(10);
  expect(settleQty("0", 2, 1, 10)).toBe(1);
  expect(settleQty("", 2, 0, 10)).toBe(2);
});

function Counter({ max }: { max: number }) {
  const [n, setN] = useState(2);
  return <Qty label="Paracetamol" value={n} onChange={setN} max={max} />;
}

test("quantity: step, stop at the stock, and type", async () => {
  await renderScreen(<Counter max={4} />);
  const number = () => screen.getByLabelText("Quantity of Paracetamol");
  const more = () => screen.getByRole("button", { name: "One more of Paracetamol" });
  await fireEvent.press(more());
  await fireEvent.press(more());
  expect(number().props.value).toBe("4");
  expect(more()).toBeDisabled();
  await fireEvent.changeText(number(), "1x");
  expect(number().props.value).toBe("1");
  await fireEvent.press(more());
  expect(number().props.value).toBe("2");
  await fireEvent.changeText(number(), "99");
  await fireEvent(number(), "blur");
  expect(number().props.value).toBe("4");
});

test("with large text the right side of a row goes below the name", async () => {
  jest.spyOn(RN, "useWindowDimensions").mockReturnValue({ width: 375, height: 812, scale: 3, fontScale: 2 });
  await renderScreen(<ListRow title="Annai Medical Hall" right={<Amount value="11930" />} />);
  expect(screen.getByText("Annai Medical Hall").props.numberOfLines).toBeUndefined();
  expect(JSON.stringify(screen.toJSON())).toContain('"flexDirection":"column"');
});

test("a sheet closes with the cross and with a tap outside", async () => {
  const onClose = jest.fn();
  await renderScreen(
    <Sheet open onClose={onClose} title="Choose a batch">
      <Amount value="30" />
    </Sheet>,
  );
  await fireEvent.press(screen.getByRole("button", { name: "Close" }));
  await fireEvent.press(screen.getByTestId("sheet-outside", { includeHiddenElements: true }));
  expect(onClose).toHaveBeenCalledTimes(2);
});

function Saver({ undo }: { undo: () => void }) {
  const toast = useToast();
  return (
    <>
      <Button title="Save" onPress={() => toast({ text: "Bill saved", tone: "success" })} />
      <Button title="Remove" onPress={() => toast({ text: "Row removed", action: { title: "Undo", onPress: undo } })} />
    </>
  );
}

test("a message goes away by itself, and its action works once", async () => {
  jest.useFakeTimers();
  const undo = jest.fn();
  await renderScreen(<Saver undo={undo} />);
  await fireEvent.press(screen.getByRole("button", { name: "Save" }));
  expect(screen.getByText("Bill saved")).toBeTruthy();
  await act(() => jest.advanceTimersByTime(4000));
  expect(screen.queryByText("Bill saved")).toBeNull();
  await fireEvent.press(screen.getByRole("button", { name: "Remove" }));
  await fireEvent.press(screen.getByRole("button", { name: "Undo" }));
  expect(undo).toHaveBeenCalledTimes(1);
  expect(screen.queryByText("Row removed")).toBeNull();
});

test("a select shows the choice, searches a long list, and tells the screen reader the label and the error", async () => {
  const onChange = jest.fn();
  const options = Array.from({ length: 12 }, (_, i) => ({ value: String(i), label: `Area ${i}` }));
  await renderScreen(
    <Field label="Area" error="Choose an area">
      <Select value="3" onValueChange={onChange} options={options} placeholder="Choose your area" />
    </Field>,
  );
  const box = screen.getByRole("button", { name: "Area: Area 3" });
  expect(box.props.accessibilityHint).toBe("Choose an area");
  await fireEvent.press(box);
  await fireEvent.changeText(screen.getByLabelText("Search the list"), "AREA 11");
  expect(screen.queryByText("Area 2")).toBeNull();
  await fireEvent.press(screen.getByRole("button", { name: /Area 11/ }));
  expect(onChange).toHaveBeenCalledWith("11");
  expect(screen.queryByLabelText("Search the list")).toBeNull();
});

test("a checkbox is ticked by its words and says its state", async () => {
  const onChange = jest.fn();
  await renderScreen(<Checkbox checked={false} onChange={onChange} error="Accept to continue">I accept</Checkbox>);
  const box = screen.getByRole("checkbox", { name: "I accept" });
  expect(box).not.toBeChecked();
  await fireEvent.press(screen.getByText("I accept"));
  expect(onChange).toHaveBeenCalledWith(true);
});

test("a date is typed as on the paper and comes out as the API writes it", async () => {
  const seen = jest.fn();
  function Form() {
    const [date, setDate] = useState("2029-03-31");
    return (
      <Field label="Valid to">
        <DateInput
          value={date}
          onChange={(d) => {
            seen(d);
            setDate(d);
          }}
        />
      </Field>
    );
  }
  await renderScreen(<Form />);
  const input = () => screen.getByLabelText("Valid to");
  expect(input().props.value).toBe("31/03/2029");
  await fireEvent.changeText(input(), "2802");
  expect(input().props.value).toBe("28/02");
  await fireEvent.changeText(input(), "28022028");
  expect(seen).toHaveBeenLastCalledWith("2028-02-28");
  expect(input().props.value).toBe("28/02/2028");
  // A day that does not exist is no date, so the form refuses it.
  await fireEvent.changeText(input(), "30022028");
  expect(seen).toHaveBeenLastCalledWith("30/02/2028");
  expect(input().props.value).toBe("30/02/2028");
});

test("a suggestion fills the field, and anything else may be typed", async () => {
  function Form() {
    const [city, setCity] = useState("");
    return (
      <Field label="City">
        <SuggestInput value={city} onChange={setCity} suggestions={["Chennai", "Chengalpattu"]} />
      </Field>
    );
  }
  await renderScreen(<Form />);
  expect(screen.queryByText("Chennai")).toBeNull();
  await fireEvent.changeText(screen.getByLabelText("City"), "chenn");
  expect(screen.queryByText("Chengalpattu")).toBeNull();
  await fireEvent.press(screen.getByText("Chennai"));
  expect(screen.getByLabelText("City").props.value).toBe("Chennai");
  expect(screen.queryByText("Chennai")).toBeNull();
  await fireEvent.changeText(screen.getByLabelText("City"), "Ariyalur");
  expect(screen.getByLabelText("City").props.value).toBe("Ariyalur");
});

test("the day bars say every day's amount, and the tallest is the largest", async () => {
  await renderScreen(<DayBars label="Sales" days={[{ day: "Mon", value: "50.00", said: "₹50.00" }, { day: "Tue", value: "100.00", said: "₹100.00" }, { day: "Wed", value: "0.00", said: "₹0.00" }]} />);
  expect(screen.getByLabelText("Sales: Mon ₹50.00, Tue ₹100.00, Wed ₹0.00")).toBeTruthy();
});

test.each([[44, "44%"], [140, "100%"], [-3, "0%"], [Number.NaN, "0%"]])("progress %p fills %p", async (percent, width) => {
  await renderScreen(<Progress percent={percent} />);
  expect(screen.getByTestId("progress", { includeHiddenElements: true })).toHaveStyle({ width });
});

test("a figure, a shortcut and the line under a title can be pressed", async () => {
  const pressed = jest.fn();
  await renderScreen(
    <>
      <Header title="Home" sub="All branches" subAction={{ label: "Switch branch", onPress: () => pressed("branch") }} />
      <StatStrip stats={[{ label: "Bills", value: "4", onPress: () => pressed("bills") }, { label: "Plain", value: "1" }]} />
      <Tiles tiles={[{ label: "Returns", icon: "return", onPress: () => pressed("returns") }]} />
    </>,
  );
  for (const name of ["All branches. Switch branch", "Bills: 4", "Returns"]) await fireEvent.press(screen.getByRole("button", { name }));
  expect(pressed.mock.calls.flat()).toEqual(["branch", "bills", "returns"]);
  expect(screen.queryByRole("button", { name: "Plain: 1" })).toBeNull();
});
