"use client";

import { useMutation } from "@tanstack/react-query";
import Link from "next/link";

import { Form, TextField } from "@/components/ui";
import { call, publicApi } from "@/lib/api/client";
import { useLinkToken } from "@/lib/link-token";

const LINK = "font-medium text-gentian underline underline-offset-4";

export default function ResetPasswordPage() {
  const token = useLinkToken();
  const reset = useMutation({
    mutationFn: (values: FormData) =>
      call(
        publicApi.POST("/api/v1/auth/password-reset/confirm", {
          body: { token: token ?? "", password: String(values.get("password")) },
        }),
      ),
  });

  if (reset.isSuccess) {
    return (
      <>
        <h1 className="mb-3">Your password is changed</h1>
        <p className="mb-6">You were logged out on all devices. Log in with the new password.</p>
        <Link href="/login" className={LINK}>
          Log in
        </Link>
      </>
    );
  }
  if (token === null) {
    return (
      <>
        <h1 className="mb-3">This link is incomplete</h1>
        <p className="mb-6">Open the link from the email again, and make sure all of it was copied.</p>
        <Link href="/forgot-password" className={LINK}>
          Request a new link
        </Link>
      </>
    );
  }
  return (
    <>
      <title>Choose a new password | Niva</title>
      <h1 className="mb-6">Choose a new password</h1>
      <Form submit="Change password" busy={reset.isPending} disabled={!token} error={reset.error} onSubmit={reset.mutate}>
        <TextField label="New password" name="password" type="password" autoComplete="new-password" minLength={8} maxLength={72} required error={reset.error} hint="At least 8 characters" />
      </Form>
      {reset.isError && (
        <Link href="/forgot-password" className={`mt-6 inline-block text-sm ${LINK}`}>
          Request a new link
        </Link>
      )}
    </>
  );
}
