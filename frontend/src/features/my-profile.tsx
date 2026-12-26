"use client";

import { useMutation, useQuery } from "@tanstack/react-query";

import { Button } from "@/components/ui";
import { MY_CARE_TEXTS } from "@/features/my-care-texts";
import { TEXTS } from "@/features/patient-chat-texts";
import { explain, Problem } from "@/features/patient-problem";
import { call, deviceApi, type patientApi } from "@/lib/api/client";
import type { Language, MyCareOverview, MyDevice } from "@/lib/api/types";

type Props = { slug: string; api: ReturnType<typeof patientApi>; language: Language; overview: MyCareOverview; onSignedOut: () => void };

/** Who is signed in, at the top of My Care, with a sign-out that is easy to find. The number comes masked. */
export function MyProfile({ slug, api, language, overview, onSignedOut }: Props) {
  const texts = MY_CARE_TEXTS[language];
  // The same query as the list of phones further down, so both show the same.
  const devices = useQuery({ queryKey: ["my-devices"], queryFn: () => call<MyDevice[]>(api.GET("/api/v1/my-care/devices")), staleTime: 0, gcTime: 0 });
  // Through the cookie, so that the browser forgets it too. Works whether or not this phone stays signed in.
  const signOut = useMutation({ mutationFn: () => call(deviceApi.POST("/api/v1/public/hospitals/{slug}/session/end", { params: { path: { slug } } })), onSuccess: onSignedOut });
  const family = overview.family.map((member) => member.fullName).join(", ");
  return (
    <section aria-labelledby="my-profile" className="grid gap-3 rounded-2xl border border-rule p-4">
      <h2 id="my-profile">{texts.profile}</h2>
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2">
        <dt className="text-ink-soft">{texts.profileName}</dt>
        <dd className="font-medium">{overview.patientName ?? texts.profileNoName}</dd>
        <dt className="text-ink-soft">{texts.profilePhone}</dt>
        <dd dir="ltr" className="font-medium">
          {overview.phone}
        </dd>
        <dt className="text-ink-soft">{texts.profileFamily}</dt>
        <dd>{family || texts.profileNoFamily}</dd>
        <dt className="text-ink-soft">{texts.profilePhones}</dt>
        <dd>{devices.data ? texts.profilePhoneCount(devices.data.length) : "…"}</dd>
      </dl>
      <Button look="danger" className="min-h-12 justify-self-start" busy={signOut.isPending} aria-describedby="sign-out-hint" onClick={() => signOut.mutate()}>
        {texts.signOut}
      </Button>
      <p id="sign-out-hint" className="text-sm text-ink-soft">
        {texts.signOutHint}
      </p>
      {signOut.error && <Problem>{explain(signOut.error, TEXTS[language], TEXTS[language].failed)}</Problem>}
    </section>
  );
}
