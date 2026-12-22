"use client";

import { useMutation } from "@tanstack/react-query";
import Link from "next/link";
import { useSyncExternalStore } from "react";

import { Form, TextField } from "@/components/ui";
import { call, publicApi } from "@/lib/api/client";
import type { User } from "@/lib/api/types";

const never = () => () => undefined;

/** The token is in the part of the link after "#", which browsers don't send to any server. */
const readToken = () => new URLSearchParams(window.location.hash.slice(1)).get("token");

export default function AcceptInvitePage() {
  const token = useSyncExternalStore(never, readToken, () => undefined);
  const accept = useMutation({
    mutationFn: (values: FormData) =>
      call<User>(
        publicApi.POST("/api/v1/invites/accept", {
          body: {
            token: token ?? "",
            displayName: String(values.get("displayName")).trim(),
            password: String(values.get("password")),
          },
        }),
      ),
  });

  if (accept.isSuccess) {
    return (
      <>
        <h1 className="mb-3">Your account is ready</h1>
        <p className="mb-6">Log in as {accept.data.email} with the password you just chose.</p>
        <Link href="/login" className="font-medium text-gentian underline underline-offset-4">
          Log in
        </Link>
      </>
    );
  }
  if (token === null) {
    return (
      <>
        <h1 className="mb-3">This link is incomplete</h1>
        <p>Open the link from your invitation again, and make sure all of it was copied.</p>
      </>
    );
  }
  return (
    <>
      <title>Accept invitation | Niva</title>
      <h1 className="mb-6">Set up your account</h1>
      <Form submit="Create account" busy={accept.isPending} disabled={!token} error={accept.error} onSubmit={accept.mutate}>
        <TextField label="Your name" name="displayName" autoComplete="name" maxLength={100} required error={accept.error} hint="As patients and colleagues should see it" />
        <TextField label="Password" name="password" type="password" autoComplete="new-password" minLength={8} maxLength={72} required error={accept.error} hint="At least 8 characters" />
      </Form>
    </>
  );
}
