"use client";

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useEffect, useState, type ReactNode } from "react";

import { ApiError } from "@/lib/api/errors";
import { sessionStore } from "@/lib/auth/session";

export function Providers({ children }: { children: ReactNode }) {
  const [client] = useState(
    () =>
      new QueryClient({
        defaultOptions: {
          queries: {
            staleTime: 15_000,
            retry: (failures, error) => failures < 2 && !(error instanceof ApiError && error.status < 500),
          },
        },
      }),
  );

  useEffect(() => {
    // One user's data must never be shown to the next one.
    let user = sessionStore.get().user?.id;
    return sessionStore.subscribe(() => {
      const next = sessionStore.get().user?.id;
      if (next !== user) {
        user = next;
        client.clear();
      }
    });
  }, [client]);

  return <QueryClientProvider client={client}>{children}</QueryClientProvider>;
}
