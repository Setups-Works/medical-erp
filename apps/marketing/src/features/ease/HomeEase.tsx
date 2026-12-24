import { SplitHeading } from "@/components/motion/SplitHeading";
import { ButtonLink } from "@/components/ui/Button";
import { medicineList } from "@/content/ease";
import { AddMedicineDemo } from "./AddMedicineDemo";
import { CountUp } from "./CountUp";
import { KeyboardDemo } from "./KeyboardDemo";
import { LanguageFeature } from "./LanguageFeature";
import { SearchDemo } from "./SearchDemo";

/** The four "everyday ease" sections of the home page. Each has a page of its own. */
export function HomeEase() {
  return (
    <>
      <section aria-labelledby="home-medicines" className="bg-soft py-16 md:py-20">
        <div className="wrap grid grid-cols-[minmax(0,1fr)] items-center gap-10 lg:grid-cols-2 lg:gap-[5vw]">
          <div>
            <SplitHeading id="home-medicines" className="h-section">Your medicines are already typed in</SplitHeading>
            <dl className="mt-8 grid gap-6">
              <div className="flex flex-col-reverse"><dt className="mt-1 text-[18px] text-ink-2">medicines to pick from</dt><dd className="text-[clamp(3.4rem,8vw,7rem)] leading-none font-semibold tracking-[-0.055em] text-green"><CountUp to={medicineList.medicines} /></dd></div>
              <div className="flex items-baseline gap-3"><dt className="order-2 text-[18px] text-ink-2">brands</dt><dd className="text-[clamp(2rem,3.4vw,2.9rem)] leading-none font-semibold tracking-[-0.045em]"><CountUp to={medicineList.brands} /></dd></div>
            </dl>
            <p className="lead mt-6 max-w-[44ch]">Type a few letters and pick one. Salt, maker, form and pack fill themselves in.</p>
            <ButtonLink href="/medicines/" className="mt-7">See the medicine list</ButtonLink>
          </div>
          <AddMedicineDemo />
        </div>
      </section>

      <section aria-labelledby="home-keyboard" className="wrap py-16 md:py-20">
        <div className="mb-8 flex flex-col justify-between gap-5 lg:flex-row lg:items-end">
          <div><SplitHeading id="home-keyboard" className="h-section">Leave the mouse alone</SplitHeading><p className="lead mt-3 max-w-[56ch]">Bill, search, open a screen or start a new order from the keys. Click one, or use your own keyboard.</p></div>
          <ButtonLink href="/keyboard/" variant="outline" className="self-start lg:self-auto">All shortcuts</ButtonLink>
        </div>
        <KeyboardDemo />
      </section>

      <section aria-labelledby="home-search" className="bg-green-wash py-16 md:py-20">
        <div className="wrap max-w-[1080px]!">
          <div className="mb-8 text-center"><SplitHeading id="home-search" className="h-section">One box finds everything</SplitHeading><p className="lead mx-auto mt-3 max-w-[52ch]">Press Ctrl K on any screen. Medicines, people, bills and pages, all in one list.</p></div>
          <SearchDemo />
          <p className="mt-6 text-center"><ButtonLink href="/search/">How search works</ButtonLink></p>
        </div>
      </section>

      <section aria-labelledby="home-languages" className="wrap py-16 md:py-20">
        <SplitHeading id="home-languages" className="h-section mb-7 md:mb-9">Speaks the language of your counter</SplitHeading>
        <LanguageFeature>
          <p className="lead mt-5 max-w-[40ch]">Each person picks their own. The owner can read English while the counter bills in Tamil.</p>
          <ButtonLink href="/languages/" variant="outline" className="mt-6">More about languages</ButtonLink>
        </LanguageFeature>
      </section>
    </>
  );
}
