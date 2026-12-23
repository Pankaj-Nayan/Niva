import { API_URL } from "@/lib/api/config";

/**
 * The backend as this server reaches it. In containers it differs from the address browsers use
 * (NEXT_PUBLIC_API_URL), for example http://backend:8080.
 */
const INTERNAL_API_URL = (process.env.NIVA_INTERNAL_API_URL ?? API_URL).replace(/\/$/, "");

/** The public name of a hospital, or undefined if it has none or the backend can't be reached in time. */
export async function hospitalName(slug: string): Promise<string | undefined> {
  try {
    const response = await fetch(`${INTERNAL_API_URL}/api/v1/public/hospitals/${encodeURIComponent(slug)}`, {
      signal: AbortSignal.timeout(2_000),
      next: { revalidate: 3600 },
    });
    if (!response.ok) {
      return undefined;
    }
    const hospital = (await response.json()) as { name?: unknown };
    return typeof hospital.name === "string" ? hospital.name : undefined;
  } catch {
    return undefined;
  }
}
