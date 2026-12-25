import type { ReactNode } from "react";

import { Lobby } from "@/components/lobby";

/** Staff login and its companions, in the same lobby as the entrance. */
export default function PublicLayout({ children }: { children: ReactNode }) {
  return (
    <Lobby>
      <div className="glass mx-auto w-full max-w-md rounded-card p-6 md:p-10">{children}</div>
    </Lobby>
  );
}
