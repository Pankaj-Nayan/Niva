# 0027. Blood Finder lists blood banks from a verified file and reaches donors only with their consent

**Status:** Accepted · **Date:** 2026-12-24

## Context

Families looking for blood call around in a hurry. Until now Blood Finder linked only to the national
directory (e-RaktKosh), because a search without verified data would mislead people in need (see the
decisions log, 2026-12-22). Two kinds of data can help: the blood banks near the hospital, which are
public, and volunteer donors, whose name and phone number are personal data. A list of donors' numbers
open to anyone would be harvested for spam and could put donors at risk.

## Decision

- A new module, `blood`, owns `blood_banks`, `blood_donors` and `blood_contact_reveals`, all with
  `hospital_id` (V29). Each hospital has its own lists.
- **Blood banks come from a verified source file.** A hospital admin imports a CSV file (name, address,
  district, phone, open_all_day, verified_on, and optionally latitude and longitude; at most 500 rows; see `docs/samples/blood-banks.csv`) and names its source, such as the state's
  blood bank directory. An import replaces the whole list. Patients see each entry with its source and
  the day it was last checked, without signing in (`GET /api/v1/public/hospitals/{slug}/blood-banks`,
  limited per IP). Niva shows no stock levels: they change by the hour, and e-RaktKosh stays linked for them.
- **Donors take part only with consent.** Staff register a donor who agreed in person
  (`POST /api/v1/blood/donors`, receptionists and admins); a patient registers themselves under My Care
  with their verified number. Both need the consent box (`@AssertTrue`), and the time and who recorded
  it are stored. Sharing the number with callers is a **separate, optional** choice (`share_phone`). A
  donor can stop at any time, and staff can withdraw a donor.
- **Searching needs a verified number.** A caller with a My Care token finds donors by blood group and
  district and sees **first names only**. Donors who agreed to share can be asked for their number; for
  the others the caller is told how many there are and to ask the hospital. A caller never sees their
  own entry.
- **Numbers are limited and recorded.** One verified number gets at most 5 donors' numbers a day, and a
  donor's number goes to at most 3 callers a day (`NIVA_BLOOD_REVEALS_PER_REQUESTER`,
  `NIVA_BLOOD_REVEALS_PER_DONOR`); asking again for the same donor doesn't count. Every reveal is stored
  with a SHA-256 of the caller's number, not the number itself. Staff see how often each donor's number
  was given.
- **The AI receptionist doesn't search for blood or give out numbers.** Blood Finder is a page; the
  model is not involved. Pages and texts say that the treating doctor and the blood bank decide which
  blood is suitable, and point to 112 in an emergency.

## Consequences

- The list is only as good as the file. Admins must re-import when the source changes; the page shows
  how old each entry is.
- Donors are matched by blood group and district only; no compatibility rules, no last-donation date,
  no eligibility check. Those are for the blood bank.
- A withdrawn donor stays in the table (without being found) so that past reveals remain explainable.
  Since 2026-12-24, a patient's export and erasure include Blood Finder, found by the patient's own
  number: the donor registration and when the number was given out are exported and deleted; where the
  patient got a donor's number, the record stays for the donor's daily limit but no longer leads to the
  patient. A donor who is not a patient of the hospital can still only withdraw; deleting such a donor on
  request is a follow-up.
- Since 2026-12-24 staff see donors' numbers masked, like patients' (ADR-0031): showing one asks for a reason,
  and viewing the list and every reveal are in the access log as a blood donor record.
- Since 2026-12-26 the page is a guided search, for patients and staff alike: group, units, area, treating
  hospital, urgent. Then the blood banks, and only after them the volunteer donors.
  - **Nearest first, worked out on the device.** A blood bank may have a latitude and longitude from its source
    file (V33). The page asks for the visitor's location only when they press the button, sorts in the browser, and
    sends the location nowhere. Only the patient pages may ask for it (`Permissions-Policy`).
  - **Stock stays unknown and says so.** Every entry reads "Stock not known: call and ask", and e-RaktKosh, the
    official source, is linked at the top.
  - Units, hospital and urgency are not stored or sent. They make the sentence to say on the phone, and "urgent"
    puts a blood bank that is always open before one that is as near.
  - Which groups go together is shown as general information, for red cells only, to be confirmed with the
    hospital. The search still finds only the group the doctor asked for.
  - **No alerts to donors.** Niva doesn't write to donors and wait for a yes; a donor says yes in advance, by
    agreeing to share the number. Alerts would need approved message templates, an answer from the donor, and a
    record of the last donation, and are a decision of their own.
