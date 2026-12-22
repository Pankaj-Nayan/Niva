"use client";

import { useMutation } from "@tanstack/react-query";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect } from "react";

import { Form, TextField } from "@/components/ui";
import { homeOf } from "@/lib/auth/roles";
import { login } from "@/lib/auth/session";
import { useSession } from "@/lib/auth/use-session";

export default function LoginPage() {
  const session = useSession();
  const router = useRouter();
  const attempt = useMutation({
    mutationFn: (values: FormData) => login(String(values.get("email")), String(values.get("password"))),
  });

  useEffect(() => {
    if (session.user) {
      router.replace(homeOf(session.user.role));
    }
  }, [session, router]);

  return (
    <>
      <title>Log in | Niva</title>
      <h1 className="mb-6">Log in</h1>
      <Form submit="Log in" busy={attempt.isPending || session.status === "authenticated"} error={attempt.error} onSubmit={attempt.mutate}>
        <TextField label="Email" name="email" type="email" autoComplete="username" required error={attempt.error} />
        <TextField label="Password" name="password" type="password" autoComplete="current-password" required error={attempt.error} />
      </Form>
      <Link href="/forgot-password" className="mt-6 inline-block text-sm font-medium text-gentian underline underline-offset-4">
        Forgot your password?
      </Link>
      <p className="mt-3 text-sm text-ink-soft">Accounts are created by invitation. Ask your administrator for one.</p>
    </>
  );
}
