import { greeting, today } from "./greeting";

test.each<[number, string | undefined, string]>([
  [0, "Kavya Raman", "Good morning, Kavya"],
  [11, " Kavya ", "Good morning, Kavya"],
  [12, "Kavya", "Good afternoon, Kavya"],
  [16, "", "Good afternoon"],
  [17, undefined, "Good evening"],
])("at %i hours, %p is greeted with %p", (hour, name, words) => {
  expect(greeting(new Date(2027, 0, 2, hour, 30), name)).toBe(words);
});

test("today is said as on the web's dashboard, late in the evening too", () => {
  expect(today(new Date(2027, 0, 2, 23, 59))).toBe("Saturday, 2 January");
  expect(today(new Date(2027, 0, 3, 0, 1))).toBe("Sunday, 3 January");
});
