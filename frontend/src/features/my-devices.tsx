"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { LANGUAGES } from "@/components/languages";
import { Button } from "@/components/ui";
import { CARE_TEXTS } from "@/features/care-texts";
import { TEXTS } from "@/features/patient-chat-texts";
import { explain, Problem } from "@/features/patient-problem";
import { call, deviceApi, type patientApi } from "@/lib/api/client";
import type { Language, MyDevice } from "@/lib/api/types";

type Props = { slug: string; api: ReturnType<typeof patientApi>; language: Language; onSignedOut: () => void };

/** The phones on which the patient stays signed in. Signing one out takes effect at once. */
export function MyDevices({ slug, api, language, onSignedOut }: Props) {
  const texts = CARE_TEXTS[language].devices;
  const client = useQueryClient();
  const [message, setMessage] = useState<string>();
  const devices = useQuery({ queryKey: ["my-devices"], queryFn: () => call<MyDevice[]>(api.GET("/api/v1/my-care/devices")), staleTime: 0, gcTime: 0 });
  const remove = useMutation({
    mutationFn: async (device: MyDevice) => {
      if (device.current) {
        // Through the cookie, so that the browser forgets it too.
        await call(deviceApi.POST("/api/v1/public/hospitals/{slug}/session/end", { params: { path: { slug } } }));
      } else {
        await call(api.DELETE("/api/v1/my-care/devices/{id}", { params: { path: { id: device.id } } }));
      }
      return device;
    },
    onSuccess: async (device) => {
      if (device.current) {
        onSignedOut();
        return;
      }
      setMessage(texts.signedOut);
      await client.invalidateQueries({ queryKey: ["my-devices"] });
    },
  });

  const date = (instant: string) => new Intl.DateTimeFormat(`${LANGUAGES[language].tag}-IN`, { day: "numeric", month: "long", year: "numeric" }).format(new Date(instant));
  return (
    <section aria-labelledby="my-devices" className="mt-8 grid gap-3 border-t border-rule pt-6">
      <h2 id="my-devices">{texts.title}</h2>
      {message && (
        <p role="status" className="border-l-4 border-linen-deep bg-linen px-4 py-2">
          {message}
        </p>
      )}
      {devices.data?.length === 0 && <p>{texts.none}</p>}
      {devices.error && <Problem>{explain(devices.error, TEXTS[language], TEXTS[language].failed)}</Problem>}
      <ul className="divide-y divide-rule border-y border-rule">
        {devices.data?.map((device) => (
          <li key={device.id} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 py-3">
            <span>
              <span className="font-medium">{device.name}</span>
              {device.current && <span className="ml-2 rounded-sm bg-gentian-tint px-2 text-sm font-medium text-gentian">{texts.current}</span>}
              <br />
              <span className="text-sm text-ink-soft">
                {texts.lastUsed} {date(device.lastUsedAt)}
              </span>
            </span>
            <Button look="danger" className="min-h-12" busy={remove.isPending && remove.variables?.id === device.id} onClick={() => remove.mutate(device)}>
              {device.current ? texts.signOutHere : texts.signOut}
            </Button>
          </li>
        ))}
      </ul>
      {remove.error && <Problem>{explain(remove.error, TEXTS[language], TEXTS[language].failed)}</Problem>}
    </section>
  );
}
