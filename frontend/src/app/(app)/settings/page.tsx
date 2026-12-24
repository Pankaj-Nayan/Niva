"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";

import { LANGUAGE_OPTIONS } from "@/components/languages";
import {
  ErrorNote,
  Form,
  Loading,
  PageHeader,
  SelectField,
} from "@/components/ui";
import { api, call } from "@/lib/api/client";
import type { CurrentHospital, Language } from "@/lib/api/types";
import {
  MessengerSimulator,
  TelegramSettingsPanel,
  WhatsAppSettingsPanel,
} from "@/features/messaging-admin";
import { useHospital } from "@/lib/queries";

export default function SettingsPage() {
  const hospital = useHospital();
  const client = useQueryClient();
  const save = useMutation({
    mutationFn: (values: FormData) =>
      call<CurrentHospital>(
        api.PUT("/api/v1/hospital/language", {
          body: { language: values.get("language") as Language },
        }),
      ),
    onSuccess: (saved) => client.setQueryData(["hospital"], saved),
  });
  return (
    <>
      <title>Settings | Niva</title>
      <PageHeader title="Settings" />
      <ErrorNote error={hospital.error} retry={() => void hospital.refetch()} />
      {hospital.isPending && <Loading what="the settings" />}
      {hospital.data && (
        <div className="max-w-md">
          <Form
            submit="Save settings"
            busy={save.isPending}
            error={save.error}
            onSubmit={save.mutate}
          >
            <SelectField
              label="Language of messages"
              name="language"
              defaultValue={hospital.data.language}
              error={save.error}
            >
              {LANGUAGE_OPTIONS}
            </SelectField>
            <p className="text-sm text-ink-soft">
              For invitations to staff, and for patients who have no language of
              their own in their record.
            </p>
          </Form>
          {save.isSuccess && (
            <p role="status" className="mt-4">
              Saved.
            </p>
          )}
        </div>
      )}
      <div className="mt-10">
        <WhatsAppSettingsPanel />
      </div>
      <div className="mt-10">
        <TelegramSettingsPanel />
      </div>
      <div className="mt-10">
        <MessengerSimulator />
      </div>
    </>
  );
}
