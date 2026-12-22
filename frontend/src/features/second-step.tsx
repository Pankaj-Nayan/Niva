"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { encode } from "uqr";

import { Button, ErrorNote, Form, Loading, TextField } from "@/components/ui";
import { call, publicApi } from "@/lib/api/client";
import { confirmSetup, verifyCode, type Challenge } from "@/lib/auth/session";

type Props = { challenge: Challenge; onNext: (next: Challenge) => void; onRestart: () => void };

/** After the password: enter a code, or set up the authenticator app first. */
export function SecondStep({ challenge, onNext, onRestart }: Props) {
  return (
    <>
      {challenge.step === "VERIFY" ? <EnterCode challenge={challenge.challenge} onNext={onNext} /> : <SetUp key={challenge.challenge} challenge={challenge.challenge} />}
      <Button look="quiet" className="mt-6 -ml-1 text-sm" onClick={onRestart}>
        Start again
      </Button>
    </>
  );
}

function EnterCode({ challenge, onNext }: { challenge: string; onNext: Props["onNext"] }) {
  const [recovering, setRecovering] = useState(false);
  const verify = useMutation({
    mutationFn: (values: FormData) => verifyCode(challenge, String(values.get("code"))),
    onSuccess: (next) => next && onNext(next),
  });
  return (
    <>
      <h1 className="mb-3">{recovering ? "Enter a recovery code" : "Enter your code"}</h1>
      <p className="mb-6">{recovering ? "Use this if you lost your device. You then set up a new one, and the old one stops working." : "Open your authenticator app and enter the code for Niva."}</p>
      <Form submit="Log in" busy={verify.isPending} error={verify.error} onSubmit={verify.mutate}>
        {recovering ? (
          <TextField key="recovery" label="Recovery code" name="code" autoComplete="off" required maxLength={40} autoFocus />
        ) : (
          <TextField key="code" label="6-digit code" name="code" inputMode="numeric" autoComplete="one-time-code" pattern="[0-9]{6}" maxLength={6} required autoFocus />
        )}
      </Form>
      <Button
        look="quiet"
        className="mt-6 -ml-1 text-sm"
        onClick={() => {
          setRecovering(!recovering);
          verify.reset();
        }}
      >
        {recovering ? "Use the authenticator app" : "I lost my device"}
      </Button>
    </>
  );
}

function SetUp({ challenge }: { challenge: string }) {
  const setup = useQuery({
    queryKey: ["mfa-setup", challenge],
    queryFn: () => call<{ secret: string; uri: string }>(publicApi.POST("/api/v1/auth/mfa/setup", { body: { challenge } })),
    // Each request replaces the secret, so never ask again behind the user's back.
    staleTime: Infinity,
    gcTime: 0,
    retry: false,
    refetchOnReconnect: false,
  });
  const confirm = useMutation({ mutationFn: (values: FormData) => confirmSetup(challenge, String(values.get("code"))) });

  if (confirm.data) {
    const { recoveryCodes, enter } = confirm.data;
    return (
      <>
        <h1 className="mb-3">Save your recovery codes</h1>
        <p className="mb-4">If you lose your device, one of these codes lets you in. They are shown only now. Print them or keep them in a password manager.</p>
        <ul aria-label="Recovery codes" className="mb-6 grid gap-1 border border-rule bg-sheet p-4 xs:grid-cols-2">
          {recoveryCodes.map((code) => (
            <li key={code}>{code}</li>
          ))}
        </ul>
        <Button look="primary" onClick={enter}>
          I saved them, continue
        </Button>
      </>
    );
  }
  return (
    <>
      <h1 className="mb-3">Set up your second login step</h1>
      <p className="mb-4">Administrators log in with a password and a code. Scan this with an authenticator app, such as Google Authenticator, Microsoft Authenticator or Aegis.</p>
      <ErrorNote error={setup.error} />
      {setup.isPending && <Loading what="the QR code" />}
      {setup.data && (
        <>
          <QrCode text={setup.data.uri} />
          <p className="my-4 text-sm">
            Can&apos;t scan it? Enter this key in the app: <span className="font-medium break-all">{setup.data.secret.replace(/(.{4})(?!$)/g, "$1 ")}</span>
          </p>
          <Form submit="Turn on" busy={confirm.isPending} error={confirm.error} onSubmit={confirm.mutate}>
            <TextField label="6-digit code from the app" name="code" inputMode="numeric" autoComplete="one-time-code" pattern="[0-9]{6}" maxLength={6} required />
          </Form>
        </>
      )}
    </>
  );
}

function QrCode({ text }: { text: string }) {
  const { data, size } = encode(text, { border: 4 });
  const path = data.flatMap((row, y) => row.map((dark, x) => (dark ? `M${x} ${y}h1v1h-1z` : ""))).join("");
  return (
    <svg role="img" aria-label="QR code for the authenticator app" viewBox={`0 0 ${size} ${size}`} shapeRendering="crispEdges" className="w-52 bg-white">
      <path d={path} fill="#000" />
    </svg>
  );
}
