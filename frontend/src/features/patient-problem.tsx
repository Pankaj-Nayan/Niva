import type { ReactNode } from "react";

import type { TEXTS } from "@/features/patient-chat-texts";
import { ApiError } from "@/lib/api/errors";
import type { Language } from "@/lib/api/types";

export function Problem({ children }: { children: ReactNode }) {
  return (
    <p role="alert" className="rounded-xl border-l-4 border-iodine bg-iodine-tint px-4 py-2">
      {children}
    </p>
  );
}

/** The backend's messages are in English, so only the kind of problem is used. */
export function explain(error: Error, texts: (typeof TEXTS)[Language], invalid: string): string {
  const status = error instanceof ApiError ? error.status : 0;
  return status === 400 ? invalid : status === 429 ? texts.tooMany : status === 404 ? texts.unavailable : texts.failed;
}
