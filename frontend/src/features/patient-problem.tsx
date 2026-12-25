import type { ReactNode } from "react";

import { Button } from "@/components/ui";
import type { TEXTS } from "@/features/patient-chat-texts";
import { ApiError } from "@/lib/api/errors";
import type { Language } from "@/lib/api/types";

/** A way past a problem, such as trying again. */
export type ProblemAction = { label: string; onClick: () => void; busy?: boolean };

/** What went wrong, in words for the patient. With an action, a card with a button to try again. */
export function Problem({ children, action }: { children: ReactNode; action?: ProblemAction }) {
  if (!action) {
    return (
      <p role="alert" className="rounded-xl border-l-4 border-iodine bg-iodine-tint px-4 py-2">
        {children}
      </p>
    );
  }
  return (
    <div role="alert" className="grid gap-3 rounded-xl border-l-4 border-iodine bg-iodine-tint px-4 py-3">
      <p className="flex gap-3">
        <svg aria-hidden="true" viewBox="0 0 24 24" className="mt-0.5 size-5 shrink-0 fill-none stroke-iodine stroke-2 [stroke-linecap:round] [stroke-linejoin:round]">
          <path d="M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0Z" />
          <path d="M12 9v4M12 17h.01" />
        </svg>
        <span>{children}</span>
      </p>
      <Button look="primary" className="justify-self-start" busy={action.busy} onClick={action.onClick}>
        {action.label}
      </Button>
    </div>
  );
}

/** The backend's messages are in English, so only the kind of problem is used. */
export function explain(error: Error, texts: (typeof TEXTS)[Language], invalid: string): string {
  const status = error instanceof ApiError ? error.status : 0;
  return status === 400 ? invalid : status === 429 ? texts.tooMany : status === 404 ? texts.unavailable : texts.failed;
}
