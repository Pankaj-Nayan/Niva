"use client";

import { useMutation } from "@tanstack/react-query";
import Link from "next/link";

import { Form, TextField } from "@/components/ui";
import { call, publicApi } from "@/lib/api/client";

export default function ForgotPasswordPage() {
  const request = useMutation({
    mutationFn: async (values: FormData) => {
      const email = String(values.get("email")).trim();
      await call(publicApi.POST("/api/v1/auth/password-reset", { body: { email } }));
      return email;
    },
  });

  return (
    <>
      <title>Reset password | Niva</title>
      {request.isSuccess ? (
        <>
          <h1 className="mb-3">Check your email</h1>
          <p>If {request.data} has an account, a link to choose a new password is on its way. It works once, for one hour.</p>
        </>
      ) : (
        <>
          <h1 className="mb-3">Reset your password</h1>
          <p className="mb-6">Enter the email address you log in with. We will send you a link to choose a new password.</p>
          <Form submit="Send link" busy={request.isPending} error={request.error} onSubmit={request.mutate}>
            <TextField label="Email" name="email" type="email" autoComplete="username" maxLength={320} required error={request.error} />
          </Form>
        </>
      )}
      <Link href="/login" className="mt-6 inline-block text-sm font-medium text-gentian underline underline-offset-4">
        Back to login
      </Link>
    </>
  );
}
