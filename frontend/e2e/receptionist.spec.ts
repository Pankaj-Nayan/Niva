import { expect, test, type Page } from "@playwright/test";

import { FakeBackend } from "./fake-backend";

// Software WebGL, so the model can load on any machine, also without a GPU (the page is told it has one)
test.use({ launchOptions: { args: ["--enable-unsafe-swiftshader", "--use-angle=swiftshader", "--ignore-gpu-blocklist"] } });

const MODEL = "**/avatar/niva.vrm";
const STILL = { name: /Niva/ };
const TALK = "/care/city-general/talk";

/** Counts the requests for the model. */
function watchModel(page: Page) {
  const seen = { requests: 0 };
  page.on("request", (request) => {
    if (request.url().endsWith("/avatar/niva.vrm")) {
      seen.requests++;
    }
  });
  return seen;
}

/** Console errors and uncaught exceptions. */
function watchErrors(page: Page) {
  const errors: string[] = [];
  page.on("console", (message) => {
    // The login page asks whether a session exists; without one the answer is 401, as it should be
    if (message.type() === "error" && !message.text().includes("status of 401")) {
      errors.push(message.text());
    }
  });
  page.on("pageerror", (error) => errors.push(String(error)));
  return errors;
}

/**
 * The colour at the bottom of the arch, in the middle and halfway to its sides: her blue top, or something else, such
 * as her shorts, a leg or the wall between two legs.
 */
async function bottomOf(page: Page, picture: string) {
  return page.evaluate(async (source) => {
    const image = new Image();
    image.src = source;
    await image.decode();
    const paper = document.createElement("canvas");
    paper.width = image.width;
    paper.height = image.height;
    const pen = paper.getContext("2d")!;
    pen.drawImage(image, 0, 0);
    return [0.42, 0.5, 0.58].map((across) => {
      const [red = 0, green = 0, blue = 0] = pen.getImageData(Math.round(image.width * across), image.height - 8, 1, 1).data;
      return blue > 150 && blue - red > 60 && red < 150 ? "blue top" : `rgb(${red}, ${green}, ${blue})`;
    });
  }, picture);
}
const ONLY_HER_TOP = ["blue top", "blue top", "blue top"];

const archPicture = async (page: Page) => `data:image/png;base64,${(await page.locator("figure > div").screenshot()).toString("base64")}`;

/** How many pixels differ clearly between two pictures of the same size. Rounding while drawing doesn't count. */
async function clearlyChanged(page: Page, first: string, second: string) {
  return page.evaluate(async (sources) => {
    const [one, two] = await Promise.all(
      sources.map(async (source) => {
        const image = new Image();
        image.src = source;
        await image.decode();
        const paper = document.createElement("canvas");
        paper.width = image.width;
        paper.height = image.height;
        const pen = paper.getContext("2d")!;
        pen.drawImage(image, 0, 0);
        return pen.getImageData(0, 0, image.width, image.height).data;
      }),
    );
    let changed = 0;
    for (let i = 0; i < one!.length; i += 4) {
      if ([0, 1, 2].some((channel) => Math.abs(one![i + channel]! - two![i + channel]!) > 32)) {
        changed++;
      }
    }
    return changed;
  }, [first, second]);
}

/** Past the moment the page would start loading the model. */
const AFTER_IDLE = 2500;

test.describe("only the still, where 3D would cost too much", () => {
  test("without WebGL the page works and shows the still", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    await page.addInitScript(() => {
      const original = HTMLCanvasElement.prototype.getContext;
      HTMLCanvasElement.prototype.getContext = function (this: HTMLCanvasElement, type: string, ...rest: unknown[]) {
        return type.includes("webgl") ? null : original.call(this, type as "2d", ...(rest as []));
      } as typeof original;
    });
    const model = watchModel(page);
    const errors = watchErrors(page);
    await page.goto("/");
    await expect(page.getByRole("img", STILL)).toBeVisible();
    await page.waitForTimeout(AFTER_IDLE);
    expect(model.requests).toBe(0);
    await expect(page.locator("canvas[data-live]")).toHaveCount(0);
    await page.getByRole("link", { name: "I'm hospital staff" }).click();
    await expect(page).toHaveURL("/login");
    expect(errors).toEqual([]);
  });

  test("with reduced motion only the still shows", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    await page.emulateMedia({ reducedMotion: "reduce" });
    const model = watchModel(page);
    await page.goto("/");
    await expect(page.getByRole("img", STILL)).toBeVisible();
    await page.waitForTimeout(AFTER_IDLE);
    expect(model.requests).toBe(0);
    // Nothing follows the pointer
    const before = await archPicture(page);
    await page.mouse.move(5, 300, { steps: 5 });
    await page.waitForTimeout(500);
    expect(await clearlyChanged(page, before, await archPicture(page))).toBeLessThan(200); // of 200,000; a turned head changes thousands
    await expect(page.locator("canvas[data-looking]")).toHaveCount(0);
  });

  for (const [name, width, height] of [["a phone", 390, 844], ["a tablet", 768, 1024], ["a desktop", 1440, 900]] as const) {
    test(`the still ends at her top on ${name}: no legs`, async ({ page, context }) => {
      await new FakeBackend("RECEPTIONIST").attach(context, false);
      await page.emulateMedia({ reducedMotion: "reduce" });
      await page.setViewportSize({ width, height });
      await page.goto("/");
      await expect(page.getByRole("img", STILL)).toBeVisible();
      expect(await bottomOf(page, await archPicture(page))).toEqual(ONLY_HER_TOP);
    });
  }

  test("with reduced motion the small figure on Talk to Niva is only the still", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    await page.emulateMedia({ reducedMotion: "reduce" });
    const model = watchModel(page);
    await page.goto(TALK);
    await expect(page.getByRole("img", { name: "Niva, the receptionist" })).toBeVisible();
    await page.waitForTimeout(AFTER_IDLE);
    expect(model.requests).toBe(0);
  });

  test("with Save-Data only the still shows", async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    await page.addInitScript(() => Object.defineProperty(navigator, "connection", { value: { saveData: true, effectiveType: "4g" } }));
    const model = watchModel(page);
    await page.goto("/");
    await expect(page.getByRole("img", STILL)).toBeVisible();
    await page.waitForTimeout(AFTER_IDLE);
    expect(model.requests).toBe(0);
  });
});

test.describe("the 3D receptionist", () => {
  test.beforeEach(async ({ page, context }) => {
    await new FakeBackend("RECEPTIONIST").attach(context, false);
    // A capable phone or computer with a graphics chip, whatever machine runs the test
    await page.addInitScript(() => {
      Object.defineProperty(navigator, "hardwareConcurrency", { get: () => 8 });
      Object.defineProperty(navigator, "deviceMemory", { get: () => 8 });
      const original = WebGL2RenderingContext.prototype.getParameter;
      WebGL2RenderingContext.prototype.getParameter = function (this: WebGL2RenderingContext, name: number) {
        return name === 0x9246 /* UNMASKED_RENDERER_WEBGL */ ? "Test GPU" : original.call(this, name);
      };
    });
  });

  test("the cards work while the model is still loading", async ({ page }) => {
    let release = () => {};
    await page.route(MODEL, async (route) => {
      await new Promise<void>((resolve) => (release = resolve));
      await route.continue().catch(() => {}); // the page may be gone by then
    });
    // The page waits up to 4 s for an idle moment first, then loads the code that asks for the model.
    const requested = page.waitForRequest((request) => request.url().endsWith("/avatar/niva.vrm"), { timeout: 15_000 });
    await page.goto("/");
    await requested; // loading, and held back
    await expect(page.getByRole("img", STILL)).toBeVisible();
    await page.getByRole("link", { name: "I'm a patient" }).click();
    await expect(page).toHaveURL("/care");
    release();
  });

  test("replaces the still in the same place, keeps the alt text, and leaves no errors", async ({ page }) => {
    test.slow(); // about 6 MB, drawn without a GPU
    const errors = watchErrors(page);
    await page.addInitScript(() => {
      const shifts = ((window as unknown as { layoutShift: number }).layoutShift = 0);
      void shifts;
      new PerformanceObserver((list) => {
        for (const entry of list.getEntries() as (PerformanceEntry & { value: number; hadRecentInput: boolean })[]) {
          if (!entry.hadRecentInput) {
            (window as unknown as { layoutShift: number }).layoutShift += entry.value;
          }
        }
      }).observe({ type: "layout-shift", buffered: true });
    });
    await page.goto("/");
    const arch = page.locator("figure > div");
    const before = await arch.boundingBox();
    await expect(page.locator("figure canvas[data-live]")).toHaveCount(1, { timeout: 60_000 });
    expect(await arch.boundingBox()).toEqual(before);
    expect(await page.evaluate(() => (window as unknown as { layoutShift: number }).layoutShift)).toBeLessThan(0.01);
    await expect(page.getByRole("img", STILL)).toBeAttached(); // hidden from sight, still read out
    await expect(page.locator("figure canvas")).toHaveAttribute("aria-hidden", "true");

    // Leaving the page stops drawing and frees the WebGL resources
    await page.getByRole("link", { name: "I'm hospital staff" }).click();
    await expect(page).toHaveURL("/login");
    await page.waitForTimeout(500);
    expect(errors).toEqual([]);
  });

  test("waves with her right hand when she appears, then stands at rest", async ({ page }) => {
    test.slow(); // about 6 MB, drawn without a GPU
    await page.goto("/");
    const canvas = page.locator("figure canvas");
    await expect(canvas).toHaveAttribute("data-live", "true", { timeout: 60_000 });
    await expect(canvas).toHaveAttribute("data-waving", "true");
    await expect(canvas).not.toHaveAttribute("data-waving", /.*/, { timeout: 10_000 });
    await expect(canvas).toHaveAttribute("data-live", "true");
  });

  test("is seen from the waist up, and looks towards the pointer until less motion is asked for", async ({ page }) => {
    test.setTimeout(150_000); // her clock follows the frames, and without a GPU there are few
    await page.setViewportSize({ width: 390, height: 844 });
    // Her picture can be read from the canvas itself; a screenshot waits for the page to hold still
    await page.addInitScript(() => {
      const original = HTMLCanvasElement.prototype.getContext;
      HTMLCanvasElement.prototype.getContext = function (this: HTMLCanvasElement, type: string, options?: object) {
        return original.call(this, type as "webgl2", type === "webgl2" ? { ...options, preserveDrawingBuffer: true } : options);
      } as typeof original;
    });
    const errors = watchErrors(page);
    await page.goto("/");
    const canvas = page.locator("figure canvas");
    await expect(canvas).toHaveAttribute("data-live", "true", { timeout: 60_000 });
    expect(await bottomOf(page, await canvas.evaluate((drawn: HTMLCanvasElement) => drawn.toDataURL()))).toEqual(ONLY_HER_TOP);

    // The pointer keeps moving until she has turned
    const point = (x: number, looking: string) =>
      expect(async () => {
        await page.mouse.move(x, 300 + Math.random() * 20);
        await expect(canvas).toHaveAttribute("data-looking", looking, { timeout: 500 });
      }).toPass({ timeout: 30_000 });
    await point(5, "left");
    await point(page.viewportSize()!.width - 5, "right");
    await expect(canvas).toHaveAttribute("data-looking", "ahead", { timeout: 60_000 }); // back to the visitor

    await page.emulateMedia({ reducedMotion: "reduce" });
    await expect(canvas).not.toHaveAttribute("data-live", /.*/);
    await expect(page.getByRole("img", STILL)).toBeVisible();
    expect(errors).toEqual([]);
  });

  test("stands small in the call card of Talk to Niva, and the page works while she loads", async ({ page }) => {
    test.slow();
    const errors = watchErrors(page);
    await page.goto(TALK);
    await expect(page.getByRole("heading", { level: 1, name: "Talk to Niva" })).toBeVisible();
    await expect(page.getByRole("img", { name: "Niva, the receptionist" })).toBeVisible();
    await page.getByLabel("Mobile number").fill("9876543210");
    await expect(page.locator("figure canvas")).toHaveAttribute("data-live", "true", { timeout: 60_000 });
    await expect(page.getByLabel("Mobile number")).toHaveValue("9876543210");
    expect(errors).toEqual([]);
  });
});
