import { ImageResponse } from "next/og";

/** Square sizes the patient app asks for: home screens (Android, iPhone) and the splash screen. */
const SIZES = new Set([180, 192, 512]);

/**
 * The icon of the installed patient app, drawn here rather than kept as image files. "maskable-512" leaves
 * the margin Android needs to cut it into a circle or another shape.
 */
export function GET(_: Request, { params }: { params: Promise<{ size: string }> }) {
  return params.then(({ size: name }) => {
    const maskable = name.startsWith("maskable-");
    const size = Number(name.replace("maskable-", ""));
    if (!SIZES.has(size)) {
      return new Response(null, { status: 404 });
    }
    const mark = size * (maskable ? 0.5 : 0.66);
    const bar = mark / 3.2;
    return new ImageResponse(
      (
        <div style={{ width: "100%", height: "100%", display: "flex", alignItems: "center", justifyContent: "center", background: "#0a2350" }}>
          <div style={{ width: mark, height: mark, borderRadius: mark / 2, background: "#ffffff", display: "flex", alignItems: "center", justifyContent: "center" }}>
            <div style={{ position: "absolute", width: bar, height: mark * 0.62, borderRadius: bar / 4, background: "#17604a" }} />
            <div style={{ position: "absolute", width: mark * 0.62, height: bar, borderRadius: bar / 4, background: "#17604a" }} />
          </div>
        </div>
      ),
      { width: size, height: size, headers: { "Cache-Control": "public, max-age=604800" } },
    );
  });
}
