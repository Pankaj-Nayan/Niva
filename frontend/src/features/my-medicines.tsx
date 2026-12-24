"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { LANGUAGES } from "@/components/languages";
import { call, patientApi } from "@/lib/api/client";
import type { Language, MyDose, MyMedicine, MyMedicines } from "@/lib/api/types";

type Api = ReturnType<typeof patientApi>;

const TEXTS: Record<Language, { title: string; note: string; taken: string; mark: string; failed: string; until: (day: string) => string }> = {
  ENGLISH: {
    title: "Today's medicines",
    note: "As your doctor or nurse entered them. Ask them if anything is unclear.",
    taken: "Taken",
    mark: "Mark as taken",
    failed: "That didn't work. Please try again.",
    until: (day) => `until ${day}`,
  },
  HINDI: {
    title: "आज की दवाइयाँ",
    note: "जैसा आपके डॉक्टर या नर्स ने दर्ज किया है। कुछ साफ़ न हो तो उन्हीं से पूछें।",
    taken: "ले ली",
    mark: "ले ली, दर्ज करें",
    failed: "यह नहीं हो पाया। कृपया फिर से कोशिश करें।",
    until: (day) => `${day} तक`,
  },
  KANNADA: {
    title: "ಇಂದಿನ ಔಷಧಿಗಳು",
    note: "ನಿಮ್ಮ ವೈದ್ಯರು ಅಥವಾ ನರ್ಸ್ ನಮೂದಿಸಿದಂತೆ. ಏನಾದರೂ ಸ್ಪಷ್ಟವಾಗದಿದ್ದರೆ ಅವರನ್ನೇ ಕೇಳಿ.",
    taken: "ತೆಗೆದುಕೊಂಡೆ",
    mark: "ತೆಗೆದುಕೊಂಡೆ ಎಂದು ಗುರುತಿಸಿ",
    failed: "ಅದು ಆಗಲಿಲ್ಲ. ದಯವಿಟ್ಟು ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.",
    until: (day) => `${day}ರವರೆಗೆ`,
  },
};

/** How early a dose can be marked, as the backend allows. */
const EARLY = 60 * 60 * 1000;

/** Medicine reminders the hospital entered for the patient and their family, with today's doses. Hidden when there are none. */
export function TodaysMedicines({ token, language }: { token: string; language: Language }) {
  const [api] = useState<Api>(() => patientApi(token));
  const medicines = useQuery({
    queryKey: ["my-medicines", token],
    queryFn: () => call<MyMedicines>(api.GET("/api/v1/my-care/medicines")),
    refetchInterval: 5 * 60_000,
  });
  const data = medicines.data;
  if (!data || data.reminders.length === 0) {
    return null;
  }
  const texts = TEXTS[language];
  const family = new Set(data.reminders.map((reminder) => reminder.patientId)).size > 1;
  return (
    <section aria-labelledby="todays-medicines" className="grid gap-3 rounded-md border border-ink-soft/50 p-4">
      <h2 id="todays-medicines" className="text-lg">
        {texts.title}
      </h2>
      <p className="text-ink-soft">{texts.note}</p>
      <ul className="grid gap-4">
        {data.reminders.map((reminder) => (
          <Medicine key={reminder.id} api={api} token={token} reminder={reminder} zone={data.timeZone} language={language} family={family} now={medicines.dataUpdatedAt} />
        ))}
      </ul>
    </section>
  );
}

type MedicineProps = { api: Api; token: string; reminder: MyMedicine; zone: string; language: Language; family: boolean; now: number };

function Medicine({ api, token, reminder, zone, language, family, now }: MedicineProps) {
  const texts = TEXTS[language];
  const tag = LANGUAGES[language].tag;
  const until = new Intl.DateTimeFormat(tag, { timeZone: "UTC", day: "numeric", month: "long" }).format(new Date(`${reminder.endDate}T00:00:00Z`));
  return (
    <li className="grid gap-1" aria-label={reminder.medicine}>
      <p>
        <span className="font-medium">{reminder.medicine}</span>
        {family && reminder.patientName && <span className="text-ink-soft"> · {reminder.patientName}</span>}
      </p>
      {reminder.instructions && <p>{reminder.instructions}</p>}
      <p className="text-sm text-ink-soft">{texts.until(until)}</p>
      <ul className="flex flex-wrap gap-2">
        {reminder.doses.map((dose) => (
          <DoseItem key={dose.dueAt} api={api} token={token} reminderId={reminder.id} dose={dose} zone={zone} language={language} now={now} />
        ))}
      </ul>
    </li>
  );
}

type DoseProps = { api: Api; token: string; reminderId: string; dose: MyDose; zone: string; language: Language; now: number };

function DoseItem({ api, token, reminderId, dose, zone, language, now }: DoseProps) {
  const texts = TEXTS[language];
  const client = useQueryClient();
  const mark = useMutation({
    mutationFn: () => call<void>(api.POST("/api/v1/my-care/medicines/{id}/taken", { params: { path: { id: reminderId } }, body: { dueAt: dose.dueAt } })),
    onSuccess: () => client.invalidateQueries({ queryKey: ["my-medicines", token] }),
  });
  const time = new Intl.DateTimeFormat(LANGUAGES[language].tag, { timeZone: zone, hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).format(new Date(dose.dueAt));
  if (dose.takenAt) {
    return (
      <li className="flex min-h-10 items-center rounded-sm bg-linen px-3 text-linen-deep">
        {time} · {texts.taken} ✓
      </li>
    );
  }
  const due = new Date(dose.dueAt).getTime() - EARLY <= now;
  return (
    <li className="grid gap-1">
      {due ? (
        <button type="button" disabled={mark.isPending} onClick={() => mark.mutate()} className="min-h-10 rounded-sm border border-gentian px-3 font-medium text-gentian hover:bg-gentian-tint disabled:opacity-55">
          {time} · {texts.mark}
        </button>
      ) : (
        <span className="flex min-h-10 items-center rounded-sm border border-rule px-3">{time}</span>
      )}
      {mark.isError && <span role="alert" className="text-sm text-iodine">{texts.failed}</span>}
    </li>
  );
}
