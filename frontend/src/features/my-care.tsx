"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useId, useRef, useState, type FormEvent } from "react";

import { LANGUAGES } from "@/components/languages";
import { Button, SelectField, TextField } from "@/components/ui";
import { MY_CARE_TEXTS, type MyCareTexts, type Relationship } from "@/features/my-care-texts";
import { MyProfile } from "@/features/my-profile";
import { explain, Problem } from "@/features/patient-problem";
import { TEXTS } from "@/features/patient-chat-texts";
import { call, type patientApi } from "@/lib/api/client";
import { ApiError } from "@/lib/api/errors";
import type { DoctorChoice, Language, MyAppointment, MyCareOverview } from "@/lib/api/types";
import { addDays, dayOf } from "@/lib/time";

type Api = ReturnType<typeof patientApi>;
type Shared = { api: Api; language: Language };
type View = { kind: "list" } | { kind: "book" } | { kind: "move"; appointment: MyAppointment } | { kind: "family" };
type FamilyMember = MyCareOverview["family"][number];

/** Days whose free times are shown at once. */
const RANGE = 7;

/** Where the profile at the top is shown: the patient area, with its own sign-out. */
type Profile = { slug: string; onSignedOut: () => void };

/** A patient's own appointments. `visible` is false while the chat is shown instead. */
export function MyCare({ api, language, visible, onExpired, profile }: Shared & { visible: boolean; onExpired: () => void; profile?: Profile }) {
  const texts = MY_CARE_TEXTS[language];
  const client = useQueryClient();
  const [view, setView] = useState<View>({ kind: "list" });
  const [message, setMessage] = useState<string>();
  const overview = useQuery({
    queryKey: ["my-care"],
    queryFn: () => call<MyCareOverview>(api.GET("/api/v1/my-care/appointments")),
    enabled: visible,
    refetchInterval: 20_000, // for the token
    staleTime: 0,
    gcTime: 0,
  });
  const ended = overview.error instanceof ApiError && (overview.error.status === 401 || overview.error.status === 409);
  useEffect(() => {
    if (ended) {
      onExpired();
    }
  }, [ended, onExpired]);

  async function finished(what: string) {
    await client.invalidateQueries({ queryKey: ["my-care"] });
    setMessage(what);
    setView({ kind: "list" });
  }

  if (!overview.data) {
    return overview.error ? <Problem>{explain(overview.error, TEXTS[language], TEXTS[language].failed)}</Problem> : <p role="status">{texts.loading}</p>;
  }
  const { patientName, timeZone, upcoming, past, family } = overview.data;
  if (view.kind === "family") {
    return <AddFamilyMember api={api} language={language} onDone={() => void finished(texts.added)} onBack={() => setView({ kind: "list" })} />;
  }
  if (view.kind !== "list") {
    const moving = view.kind === "move" ? view.appointment : undefined;
    return <ChooseTime api={api} language={language} zone={timeZone} moving={moving} needsName={patientName === null} family={family} onDone={() => void finished(moving ? texts.moved : texts.booked)} onBack={() => setView({ kind: "list" })} />;
  }
  const whom = family.length > 0 ? (appointment: MyAppointment) => appointment.patientName : () => null;
  return (
    <div className="grid gap-6">
      {message && (
        <p role="status" className="border-l-4 border-linen-deep bg-linen px-4 py-2">
          {message}
        </p>
      )}
      {profile && <MyProfile slug={profile.slug} api={api} language={language} overview={overview.data} onSignedOut={profile.onSignedOut} />}
      <section className="grid gap-3">
        <h2>{texts.upcoming}</h2>
        {upcoming.length === 0 && <p>{texts.none}</p>}
        <ul className="grid gap-4">
          {upcoming.map((appointment) => (
            <li key={appointment.id} className="grid gap-3 border border-rule p-4">
              <Summary appointment={appointment} zone={timeZone} language={language} patient={whom(appointment)} />
              {appointment.token && <Token token={appointment.token} texts={texts} />}
              <Actions api={api} language={language} appointment={appointment} onMove={() => setView({ kind: "move", appointment })} onCancelled={() => void finished(texts.cancelled)} />
            </li>
          ))}
        </ul>
        <Button
          look="primary"
          className="min-h-12 justify-self-start"
          onClick={() => {
            setMessage(undefined);
            setView({ kind: "book" });
          }}
        >
          {texts.book}
        </Button>
      </section>
      <section className="grid gap-3">
        <h2>{texts.family}</h2>
        {family.length === 0 && <p>{patientName === null ? texts.familyLater : texts.familyNone}</p>}
        <ul className="grid gap-1 empty:hidden">
          {family.map((member) => (
            <li key={member.id}>
              <span className="font-medium">{member.fullName}</span> <span className="text-ink-soft">({texts.relationships[member.relationship]})</span>
            </li>
          ))}
        </ul>
        {patientName !== null && (
          <Button
            className="min-h-12 justify-self-start"
            onClick={() => {
              setMessage(undefined);
              setView({ kind: "family" });
            }}
          >
            {texts.addFamily}
          </Button>
        )}
      </section>
      {past.length > 0 && (
        <section className="grid gap-2">
          <h2>{texts.past}</h2>
          <ul className="divide-y divide-rule border-y border-rule">
            {past.map((appointment) => (
              <li key={appointment.id} className="flex flex-wrap justify-between gap-x-4 py-2">
                <span>
                  {formatMoment(appointment.startAt, timeZone, language)}
                  <br />
                  {appointment.doctorName}
                  {whom(appointment) && ` · ${whom(appointment)}`}
                </span>
                <span className="text-ink-soft">{texts.status[appointment.status]}</span>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}

function Summary({ appointment, zone, language, patient }: { appointment: MyAppointment; zone: string; language: Language; patient: string | null }) {
  return (
    <p>
      <span className="text-lg font-semibold">{formatMoment(appointment.startAt, zone, language)}</span>
      <br />
      {appointment.doctorName}
      {patient && (
        <>
          <br />
          {MY_CARE_TEXTS[language].forWhom}: {patient}
        </>
      )}
    </p>
  );
}

/** Somebody without a phone of their own, reached through the number of this patient, who agrees to it here. */
function AddFamilyMember({ api, language, onDone, onBack }: Shared & { onDone: () => void; onBack: () => void }) {
  const texts = MY_CARE_TEXTS[language];
  const heading = useRef<HTMLHeadingElement>(null);
  useEffect(() => heading.current?.focus(), []);
  const add = useMutation({
    mutationFn: (values: FormData) =>
      call(
        api.POST("/api/v1/my-care/family", {
          body: {
            fullName: String(values.get("fullName") ?? "").trim(),
            relationship: values.get("relationship") as Relationship,
            dateOfBirth: (values.get("dateOfBirth") as string | null) || undefined,
            consent: values.get("consent") === "on",
          },
        }),
      ),
    onSuccess: onDone,
  });
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    add.mutate(new FormData(event.currentTarget));
  }
  return (
    <form onSubmit={submit} className="grid gap-5">
      <h2 ref={heading} tabIndex={-1}>
        {texts.addFamily}
      </h2>
      <TextField label={texts.familyName} name="fullName" required maxLength={100} autoComplete="off" />
      <SelectField label={texts.relation} name="relationship" required defaultValue="">
        <option value="" disabled />
        {Object.entries(texts.relationships).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </SelectField>
      <TextField label={texts.dateOfBirth} name="dateOfBirth" type="date" />
      <label className="flex min-h-12 items-center gap-3 font-medium">
        <input type="checkbox" name="consent" required className="size-6 shrink-0 accent-gentian" />
        {texts.consent}
      </label>
      {add.error && <Problem>{add.error instanceof ApiError && add.error.status === 409 ? texts.full : explain(add.error, TEXTS[language], TEXTS[language].failed)}</Problem>}
      <div className="flex flex-wrap gap-3">
        <Button type="submit" look="primary" busy={add.isPending} className="min-h-12">
          {texts.add}
        </Button>
        <Button type="button" className="min-h-12" onClick={onBack}>
          {texts.back}
        </Button>
      </div>
    </form>
  );
}

function Token({ token, texts }: { token: NonNullable<MyAppointment["token"]>; texts: MyCareTexts }) {
  const called = token.status === "CALLED";
  const explanation = called ? texts.called : token.status === "DONE" ? texts.done : token.ahead === 0 ? texts.aheadNone : `${texts.ahead} ${token.ahead}`;
  return (
    // Read out when it changes: the patient may not be looking at the screen.
    <div role="status" className={`flex items-center gap-4 px-4 py-3 ${called ? "bg-linen-deep text-white" : "bg-linen text-linen-deep"}`}>
      <p className="shrink-0 text-center">
        <span className="block text-sm">{texts.token}</span>
        <span className="block text-4xl leading-tight font-semibold">{token.number}</span>
      </p>
      <p className={called ? "text-lg font-semibold" : ""}>{explanation}</p>
    </div>
  );
}

function Actions({ api, language, appointment, onMove, onCancelled }: Shared & { appointment: MyAppointment; onMove: () => void; onCancelled: () => void }) {
  const texts = MY_CARE_TEXTS[language];
  const [asking, setAsking] = useState(false);
  const [now] = useState(() => Date.now());
  const cancel = useMutation({
    mutationFn: () => call(api.POST("/api/v1/my-care/appointments/{id}/cancel", { params: { path: { id: appointment.id } } })),
    onSuccess: onCancelled,
  });
  if (Date.parse(appointment.startAt) <= now || appointment.token?.status === "CALLED") {
    return null;
  }
  return (
    <div className="grid gap-2">
      {asking && <p id={`sure-${appointment.id}`}>{texts.cancelSure}</p>}
      <div className="flex flex-wrap gap-3">
        {asking ? (
          <>
            <Button look="danger" className="min-h-11" busy={cancel.isPending} aria-describedby={`sure-${appointment.id}`} autoFocus onClick={() => cancel.mutate()}>
              {texts.cancelYes}
            </Button>
            <Button className="min-h-11" onClick={() => setAsking(false)}>
              {texts.keep}
            </Button>
          </>
        ) : (
          <>
            <Button className="min-h-11" onClick={onMove}>
              {texts.move}
            </Button>
            <Button look="danger" className="min-h-11" onClick={() => setAsking(true)}>
              {texts.cancel}
            </Button>
          </>
        )}
      </div>
      {cancel.error && <Problem>{explain(cancel.error, TEXTS[language], TEXTS[language].failed)}</Problem>}
    </div>
  );
}

type ChooseTimeProps = Shared & { zone: string; moving?: MyAppointment; needsName: boolean; family: FamilyMember[]; onDone: () => void; onBack: () => void };

/** For a new appointment, or a new time for an existing one. */
function ChooseTime({ api, language, zone, moving, needsName, family, onDone, onBack }: ChooseTimeProps) {
  const texts = MY_CARE_TEXTS[language];
  const heading = useRef<HTMLHeadingElement>(null);
  const [doctorId, setDoctorId] = useState(moving?.doctorId ?? "");
  const [today] = useState(() => dayOf(Date.now(), zone));
  const [from, setFrom] = useState(today);
  const [startAt, setStartAt] = useState<string>();
  // Sent again after a lost answer, it must not book twice.
  const [key, setKey] = useState(() => crypto.randomUUID());
  const doctors = useQuery({ queryKey: ["my-care-doctors"], queryFn: () => call<DoctorChoice[]>(api.GET("/api/v1/my-care/doctors")), enabled: !moving, gcTime: 0 });
  const times = useQuery({
    queryKey: ["my-care-times", doctorId, from],
    queryFn: () => call<{ startAt: string }[]>(api.GET("/api/v1/my-care/doctors/{id}/slots", { params: { path: { id: doctorId }, query: { from, to: addDays(from, RANGE - 1) } } })),
    enabled: doctorId !== "",
    staleTime: 0,
    gcTime: 0,
  });
  const save = useMutation({
    mutationFn: async ({ fullName, patientId }: { fullName?: string; patientId?: string }) => {
      if (moving) {
        await call(api.POST("/api/v1/my-care/appointments/{id}/reschedule", { params: { path: { id: moving.id } }, body: { startAt: startAt ?? "" } }));
      } else {
        await call(api.POST("/api/v1/my-care/appointments", { params: { header: { "Idempotency-Key": key } }, body: { doctorId, startAt: startAt ?? "", fullName, patientId } }));
      }
    },
    onSuccess: onDone,
    onError: (error) => {
      if (error instanceof ApiError && error.status === 409) {
        setStartAt(undefined);
        void times.refetch();
      }
    },
  });
  useEffect(() => heading.current?.focus(), []);

  function choose(time: string | undefined) {
    setStartAt(time);
    setKey(crypto.randomUUID());
  }
  function show(day: string) {
    setFrom(day);
    choose(undefined);
  }
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const values = new FormData(event.currentTarget);
    const name = values.get("fullName");
    save.mutate({ fullName: name ? String(name).trim() : undefined, patientId: (values.get("patientId") as string | null) || undefined });
  }

  const days = new Map<string, string[]>();
  for (const { startAt: time } of times.data ?? []) {
    const day = dayOf(time, zone);
    days.set(day, [...(days.get(day) ?? []), time]);
  }
  const error = doctors.error ?? times.error;
  return (
    <form onSubmit={submit} className="grid gap-5">
      <h2 ref={heading} tabIndex={-1}>
        {moving ? texts.move : texts.book}
      </h2>
      {moving && <Summary appointment={moving} zone={zone} language={language} patient={family.length > 0 ? moving.patientName : null} />}
      {!moving && family.length > 0 && (
        <SelectField label={texts.forWhom} name="patientId" defaultValue="">
          <option value="">{texts.myself}</option>
          {family.map((member) => (
            <option key={member.id} value={member.id}>
              {member.fullName}
            </option>
          ))}
        </SelectField>
      )}
      {!moving && (
        <SelectField
          label={texts.doctor}
          name="doctor"
          required
          value={doctorId}
          onChange={(event) => {
            setDoctorId(event.target.value);
            show(today);
          }}
        >
          <option value="">{texts.chooseDoctor}</option>
          {doctors.data?.map((doctor) => (
            <option key={doctor.id} value={doctor.id}>
              {[doctor.name, doctor.specialization ?? doctor.department].join(", ")}
            </option>
          ))}
        </SelectField>
      )}
      {error && <Problem>{explain(error, TEXTS[language], TEXTS[language].failed)}</Problem>}
      {doctorId && times.isPending && <p role="status">{TEXTS[language].loading}</p>}
      {times.data && (
        <>
          {days.size === 0 && <p role="status">{texts.noTimes}</p>}
          {[...days].map(([day, found]) => (
            <Day key={day} times={found} zone={zone} language={language} chosen={startAt} onChoose={choose} />
          ))}
          <div className="flex flex-wrap gap-x-6">
            {from > today && (
              <Button look="quiet" onClick={() => show(addDays(from, -RANGE))}>
                {texts.earlier}
              </Button>
            )}
            <Button look="quiet" onClick={() => show(addDays(from, RANGE))}>
              {texts.later}
            </Button>
          </div>
        </>
      )}
      {!moving && needsName && doctorId && <TextField label={texts.name} name="fullName" autoComplete="name" required maxLength={100} />}
      {save.error && <Problem>{save.error instanceof ApiError && save.error.status === 409 ? texts.taken : explain(save.error, TEXTS[language], TEXTS[language].failed)}</Problem>}
      {/* Stays in view: on a phone the list of times is long. */}
      <div className="sticky bottom-0 -mx-4 -mb-4 grid gap-3 border-t border-rule bg-sheet p-4">
        {startAt && <p className="font-semibold">{formatMoment(startAt, zone, language)}</p>}
        <div className="flex flex-wrap gap-3">
          <Button type="submit" look="primary" className="min-h-12" disabled={!startAt} busy={save.isPending}>
            {moving ? texts.confirmMove : texts.confirmBook}
          </Button>
          <Button className="min-h-12" onClick={onBack}>
            {texts.back}
          </Button>
        </div>
      </div>
    </form>
  );
}

type DayProps = { times: string[]; zone: string; language: Language; chosen?: string; onChoose: (time: string) => void };

function Day({ times, zone, language, chosen, onChoose }: DayProps) {
  const id = useId();
  return (
    <div role="group" aria-labelledby={id} className="grid gap-2">
      <h3 id={id} className="font-medium">
        {format(times[0] ?? "", zone, language, { weekday: "long", day: "numeric", month: "long" })}
      </h3>
      <div className="flex flex-wrap gap-2">
        {times.map((time) => (
          <button key={time} type="button" aria-pressed={time === chosen} onClick={() => onChoose(time)} className="min-h-11 rounded-sm bg-linen px-3 text-linen-deep hover:bg-linen-deep hover:text-white aria-pressed:bg-linen-deep aria-pressed:text-white">
            {format(time, zone, language, { hour: "2-digit", minute: "2-digit", hourCycle: "h23" })}
          </button>
        ))}
      </div>
    </div>
  );
}

function format(instant: string, zone: string, language: Language, options: Intl.DateTimeFormatOptions): string {
  return new Intl.DateTimeFormat(`${LANGUAGES[language].tag}-IN`, { timeZone: zone, ...options }).format(new Date(instant));
}

export const formatMoment = (instant: string, zone: string, language: Language) =>
  format(instant, zone, language, { weekday: "short", day: "numeric", month: "long", hour: "2-digit", minute: "2-digit", hourCycle: "h23" });
