"use client";

import { useMutation } from "@tanstack/react-query";
import { useRef } from "react";

import { Form, PageHeader, TextField } from "@/components/ui";
import { changePassword } from "@/lib/auth/session";
import { useSession } from "@/lib/auth/use-session";

export default function AccountPage() {
  const email = useSession().user?.email;
  return (
    <>
      <title>My account | Niva</title>
      <PageHeader title="My account" />
      <p className="mb-8">You are logged in as {email}.</p>
      <ChangePassword />
    </>
  );
}

function ChangePassword() {
  const fields = useRef<HTMLDivElement>(null);
  const change = useMutation({
    mutationFn: (values: FormData) => changePassword(String(values.get("currentPassword")), String(values.get("newPassword"))),
    onSuccess: () => fields.current?.closest("form")?.reset(),
  });
  return (
    <section className="max-w-md">
      <h2 className="mb-3">Change password</h2>
      <Form submit="Change password" busy={change.isPending} error={change.error} onSubmit={change.mutate}>
        <div ref={fields} className="grid gap-4">
          <TextField label="Current password" name="currentPassword" type="password" autoComplete="current-password" required maxLength={72} error={change.error} />
          <TextField label="New password" name="newPassword" type="password" autoComplete="new-password" required minLength={8} maxLength={72} error={change.error} hint="At least 8 characters. You are logged out on all other devices." />
        </div>
      </Form>
      {change.isSuccess && (
        <p role="status" className="mt-4">
          Your password is changed.
        </p>
      )}
    </section>
  );
}
