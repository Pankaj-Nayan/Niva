import { hospitalName } from "@/lib/server-hospital";

/**
 * Makes the services of one hospital an app that patients can put on their home screen. Each hospital is an
 * app of its own: its own name, start page and stored data.
 */
export async function GET(_: Request, { params }: { params: Promise<{ hospital: string }> }) {
  const { hospital: slug } = await params;
  const name = (await hospitalName(slug)) ?? "Hospital care";
  const start = `/care/${encodeURIComponent(slug)}`;
  const manifest = {
    id: start,
    name,
    short_name: name.length > 12 ? "Care" : name,
    description: "Appointments, today's token and the hospital's assistant",
    start_url: start,
    scope: start,
    display: "standalone",
    orientation: "portrait",
    background_color: "#ffffff",
    theme_color: "#43297f",
    icons: [
      { src: "/app-icon/192", sizes: "192x192", type: "image/png", purpose: "any" },
      { src: "/app-icon/512", sizes: "512x512", type: "image/png", purpose: "any" },
      { src: "/app-icon/maskable-512", sizes: "512x512", type: "image/png", purpose: "maskable" },
    ],
  };
  return new Response(JSON.stringify(manifest), {
    headers: { "Content-Type": "application/manifest+json", "Cache-Control": "public, max-age=3600" },
  });
}
