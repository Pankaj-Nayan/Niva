"""Checks a running stack (docker compose --profile app) through its public addresses.

Books, moves and cancels appointments in the demo hospital, by API and by chat, so the backend, the
AI receptionist (mock provider), MySQL and Redis are all involved. Needs only Python's standard library,
and Docker to read the verification code that the development SMS sender logs.

    NIVA_DEMO_PASSWORD=... python infrastructure/smoke_test.py
"""

import json
import os
import re
import shlex
import subprocess
import sys
import time
import uuid
from datetime import date, timedelta
from urllib.error import HTTPError
from urllib.request import Request, urlopen

API = os.environ.get("API_URL", "http://localhost:8080")
WEB = os.environ.get("WEB_URL", "http://localhost:3000")
BACKEND_LOG = os.environ.get(
    "BACKEND_LOG_COMMAND", "docker compose -f infrastructure/docker-compose.yml --profile app logs backend"
)
VOICE_LOG = os.environ.get(
    "VOICE_LOG_COMMAND", "docker compose -f infrastructure/docker-compose.yml --profile app logs voice-agent"
)
PS_COMMAND = os.environ.get(
    "PS_COMMAND", "docker compose -f infrastructure/docker-compose.yml --profile app ps --all --format json"
)
PASSWORD = os.environ.get("NIVA_DEMO_PASSWORD", "")
SERVICES = ("mysql", "redis", "backend", "ai-receptionist", "voice-agent", "livekit", "frontend")


def _split(command):
    # POSIX rules would drop the backslashes of Windows paths.
    return shlex.split(command, posix=os.name != "nt")


def http(method, url, body=None, token=None, **headers):
    headers = {name.replace("_", "-"): value for name, value in headers.items()}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    if body is not None:
        headers["Content-Type"] = "application/json"
    request = Request(url, None if body is None else json.dumps(body).encode(), headers, method=method)
    try:
        with urlopen(request, timeout=60) as response:
            return response.status, response.read().decode(), response.headers
    except HTTPError as error:
        return error.code, error.read().decode(), error.headers


def api(method, path, body=None, token=None, expect=200, **headers):
    status, text, _ = http(method, f"{API}/api/v1{path}", body, token, **headers)
    if status != expect:
        sys.exit(f"FAILED {method} {path}: expected {expect}, got {status}: {text[:500]}")
    return json.loads(text) if text else None


def check(what, condition, detail=""):
    if not condition:
        sys.exit(f"FAILED {what} {detail}")
    print(f"ok  {what}")


def login(name):
    return api("POST", "/auth/login", {"email": f"{name}@demo.test", "password": PASSWORD})["accessToken"]


def sms_code(phone):
    """The development sender writes text messages to the backend's log."""
    for _ in range(10):
        log = subprocess.run(_split(BACKEND_LOG), capture_output=True, encoding="utf-8", errors="replace").stdout
        found = re.findall(rf"\[dev SMS\] to {re.escape(phone)}: .*?\b(\d{{6}})\b", log)
        if found:
            return found[-1]
        time.sleep(1)
    sys.exit("FAILED no verification code in the backend's log")


def patient_chat(reception):
    """On the hospital's website: verify a phone number, book, and try to reach another patient's data."""
    status, page, headers = http("GET", f"{WEB}/chat/demo")
    check("the patient chat may be framed", status == 200 and "https:" in headers["Content-Security-Policy"].split("frame-ancestors")[1])
    check("the widget script is served", "data-hospital" in http("GET", f"{WEB}/widget.js")[1])
    status, page, _ = http("GET", f"{WEB}/patient/demo/")
    check("former links lead to the patient services", status == 200 and "<title>Patients" in page)
    hospital = "/public/hospitals/demo"
    phone = f"+9196{uuid.uuid4().int % 10**8:08d}"
    verification = api("POST", f"{hospital}/verifications", {"phone": phone, "language": "HINDI"}, expect=202)
    confirm = f"{hospital}/verifications/{verification['id']}/confirm"
    code = sms_code(phone)
    api("POST", confirm, {"code": "000000" if code != "000000" else "000001"}, expect=400)
    token = api("POST", confirm, {"code": code})["token"]
    check("the patient logs in with a one-time code by SMS (development sender)", bool(token))
    api("POST", confirm, {"code": code}, expect=400)
    check("a code works once", True)
    api("GET", "/patients", token=token, expect=401)
    say = lambda message: api("POST", "/patient-chat/messages", {"message": message}, token)  # noqa: E731
    api("POST", "/patient-chat/messages", {"message": "नमस्ते"}, token, expect=409)
    api("POST", "/patient-chat/consent", {"noticeVersion": "2026-12"}, token, expect=204)
    check("the assistant answers only after the patient agreed", True)
    voice_call(token)
    say("मुझे Dr. Meera Rao से अपॉइंटमेंट चाहिए")
    say("1")
    question = say("मेरा नाम रवि कुमार")
    check("the patient is asked to confirm, with the verified number", phone in question["reply"], question)
    check("the patient can book in Hindi", "बुक हो गया है" in say("हाँ")["reply"])
    found = api("POST", "/patients/search", {"query": phone, "page": 0, "size": 20}, reception)
    check("staff see the new patient", len(found["items"]) == 1, found)
    say("मेरा अपॉइंटमेंट रद्द करें")
    check("the patient can cancel", "रद्द हो गया है" in say("हाँ")["reply"])

    answer = say("परामर्श शुल्क कितना है?")
    check("a question is answered from an approved document", answer["source"] and answer["source"]["title"] == "Fees", answer)
    answer = say("What are the visiting hours?")
    check("the visiting hours come from an approved document", answer["source"] and answer["source"]["title"] == "Visiting rules", answer)
    question = f"Is there a canteen? {phone[-4:]}"
    check("a question without a document gets no answer", say(question)["source"] is None)
    tasks = api("GET", "/receptionist/callbacks?size=100", token=reception)["items"]
    task = next((t for t in tasks if t["question"] == question), None)
    check("it becomes a task for staff, with the number masked", task and task["phone"].endswith(phone[-4:]) and phone not in task["phone"], tasks)
    shown = api("POST", f"/receptionist/callbacks/{task['id']}/reveal", {"reason": "CALLING_PATIENT"}, reception)
    check("staff reveal the number with a reason", shown["phone"] == phone)
    api("POST", f"/receptionist/callbacks/{task['id']}/close", token=reception)

    doctor = next(d for d in api("GET", "/my-care/doctors", token=token) if d["name"] == "Dr. Meera Rao")
    day = date.today() + timedelta(days=9)
    times = api("GET", f"/my-care/doctors/{doctor['id']}/slots?from={day}&to={day}", token=token)
    mine = api("POST", "/my-care/appointments", {"doctorId": doctor["id"], "startAt": times[0]["startAt"]}, token)
    upcoming = api("GET", "/my-care/appointments", token=token)["upcoming"]
    check("the patient books without the assistant", [a["id"] for a in upcoming] == [mine["id"]], upcoming)
    api("POST", f"/my-care/appointments/{mine['id']}/cancel", token=token, expect=204)
    sent = next(a for a in api("GET", "/my-care/messages", token=token)["appointments"] if a["id"] == mine["id"])
    check("the patient sees what was sent", [m["kind"] for m in sent["messages"]] == ["BOOKED", "CANCELLED"], sent)
    api("GET", "/my-care/appointments", token=reception, expect=401)
    api("POST", "/patient-chat/end", token=token, expect=204)
    api("GET", "/my-care/appointments", token=token, expect=409)
    check("access ends with the session", True)
    numbers = [t["number"] for t in api("GET", "/queue", token=reception)]
    check("today's patients have tokens", len(numbers) > 0 and min(numbers) == 1, numbers)


def demo_patients(admin):
    """Becoming a made-up patient without a code: only the listed ones, and never unnoticed."""
    offered = api("GET", "/public/hospitals/demo")["demoPatients"]
    check("the demo hospital offers its made-up patients", len(offered) == 4 and "phone" not in offered[0], offered)
    sign_in = "/public/hospitals/demo/session/demo"
    started = api("POST", sign_in, {"patient": "meenakshi", "language": "ENGLISH"})
    care = api("GET", "/my-care/appointments", token=started["token"])
    check("a demo patient signs in without a code", care["patientName"] == "Meenakshi Kulkarni" and care["upcoming"], care)
    api("POST", sign_in, {"patient": "+919000000001", "language": "ENGLISH"}, expect=404)
    log = api("GET", f"/access-log?action=DEMO_SIGN_IN&actorId={started['conversationId']}", token=admin)["items"]
    check("the sign-in is in the access log", len(log) == 1, log)


def voice_call(token):
    """The backend signs the LiveKit tokens and calls the agent; the agent's joining shows that LiveKit accepts them."""
    conversation = api("GET", "/patient-chat/conversation", token=token)
    check("the conversation offers calls", conversation["calls"] is True, conversation)
    started = api("POST", "/patient-chat/calls", token=token)
    check("a call starts, with simulated speech", started["simulatedSpeech"] and started["token"], started)
    api("POST", "/patient-chat/calls", token=token, expect=409)
    check("one call at a time", True)
    for _ in range(30):
        log = subprocess.run(_split(VOICE_LOG), capture_output=True, encoding="utf-8", errors="replace").stdout
        if "joined the room" in log:
            check("the voice agent joins the call's room", True)
            return
        time.sleep(1)
    sys.exit("FAILED the voice agent did not join the room:\n" + log[-2000:])


def services_healthy():
    out = subprocess.run(_split(PS_COMMAND), capture_output=True, text=True, check=True).stdout.strip()
    # One object per line, or one array in older versions of Compose
    rows = json.loads(out) if out.startswith("[") else [json.loads(line) for line in out.splitlines() if line]
    found = {row["Service"]: (row["State"], row.get("Health", "")) for row in rows}
    for service in SERVICES:
        state, health = found.get(service, ("missing", ""))
        check(f"{service} is running" + (" and healthy" if health else ""), state == "running" and health in ("", "healthy"), found)


def day_board(reception):
    today = date.today()
    board = api("GET", f"/appointments?from={today - timedelta(days=1)}&to={today + timedelta(days=1)}", token=reception)
    check("the day board has the demo appointments", len(board) > 0, board)
    phones = [a["patientPhone"] for a in board if a["patientPhone"]]
    check("numbers on the day board are masked", phones and all("•" in p for p in phones), phones)
    counts = api("GET", "/receptionist/workload", token=reception)
    check("the menu gets its counts", sorted(counts) == ["callbacks", "handovers", "live"], counts)
    check("staff are told that this is a demo", api("GET", "/hospital", token=reception)["demo"] is True)
    status, page, _ = http("GET", f"{WEB}/appointments")
    check("the day board page is served", status == 200 and "Niva" in page)


def developer_tools(admin, others):
    for token in others:
        api("GET", "/dev-tools/services", token=token, expect=403)
    check("developer tools are refused to everybody but hospital admins", True)
    modes = {s["name"]: s["mode"] for s in api("GET", "/dev-tools/services", token=admin)["services"]}
    check("the backend reaches the AI receptionist, in mock mode", modes.get("AI receptionist") == "SIMULATED", modes)
    check("the backend reaches the voice agent, with mock speech", modes.get("Voice calls") == "SIMULATED", modes)


def main():
    if not PASSWORD:
        sys.exit("Set NIVA_DEMO_PASSWORD to the password of the demo accounts")
    services_healthy()

    status, page, headers = http("GET", f"{WEB}/login")
    check("frontend serves the login page", status == 200 and "Niva" in page)
    check("frontend sends a content security policy", API in headers["Content-Security-Policy"])
    status, _, headers = http(
        "OPTIONS", f"{API}/api/v1/auth/login", Origin=WEB, Access_Control_Request_Method="POST"
    )
    check("backend accepts the frontend's origin", headers["Access-Control-Allow-Origin"] == WEB)
    status, _, _ = http(
        "OPTIONS", f"{API}/api/v1/auth/login", Origin="http://evil.test", Access_Control_Request_Method="POST"
    )
    check("backend rejects other origins", status == 403)
    check("actuator exposes no environment", http("GET", f"{API}/actuator/env")[0] in (401, 404))

    platform, admin, reception, doctor, nurse = map(login, ("platform", "admin", "reception", "doctor", "nurse"))
    check("all demo accounts can log in", True)
    api("GET", "/staff", token=reception, expect=403)
    api("GET", "/patients/" + str(uuid.uuid4()), token=platform, expect=403)
    api("GET", "/patients/" + str(uuid.uuid4()), token=nurse, expect=403)
    api("GET", "/receptionist/urgent", token=nurse)
    check("roles are enforced", len(api("GET", "/staff", token=admin)) == 4)
    day_board(reception)
    developer_tools(admin, (reception, doctor, nurse, platform))

    # By API: book, book again with the same key, take a used slot, move, cancel
    me = api("GET", "/doctors/me", token=doctor)
    day = date.today() + timedelta(days=8)
    slots = api("GET", f"/doctors/{me['id']}/slots?from={day}&to={day}", token=reception)
    phone = f"+9198{uuid.uuid4().int % 10**8:08d}"
    patient = api("POST", "/patients", {"fullName": "Smoke Test", "phone": phone}, reception, 201)
    booking = {"patientId": patient["id"], "doctorId": me["id"], "startAt": slots[0]["startAt"]}
    key = str(uuid.uuid4())
    first = api("POST", "/appointments", booking, reception, 201, Idempotency_Key=key)
    status, text, _ = http("POST", f"{API}/api/v1/appointments", booking, reception, Idempotency_Key=key)
    check("a repeated booking returns the first one", status in (200, 201) and json.loads(text)["id"] == first["id"])
    api("POST", "/appointments", booking, reception, 409)
    check("a slot can't be booked twice", True)
    api("POST", f"/appointments/{first['id']}/reschedule", {"startAt": slots[1]["startAt"]}, reception)
    api("POST", f"/appointments/{first['id']}/cancel", {"reason": "Smoke test"}, reception)
    check("an appointment can be moved and cancelled", True)
    log = api("GET", f"/access-log?patientId={patient['id']}", token=admin)["items"]
    check(
        "the admin sees who changed the patient's data",
        [e["action"] for e in log] == ["CANCELLED", "MOVED", "BOOKED", "CREATED"] and all(e["actorName"] for e in log),
        log,
    )
    api("GET", "/access-log", token=reception, expect=403)

    # By chat: browser -> backend -> AI service -> tool API of the backend
    chat = api("POST", "/receptionist/sessions", {"language": "ENGLISH", "callerAgreed": True}, reception, 201)
    path = f"/receptionist/sessions/{chat['id']}"
    say = lambda message: api("POST", f"{path}/messages", {"message": message}, reception)  # noqa: E731
    offer = say("I want to book an appointment with Dr. Meera Rao")
    check("the assistant offers real free times", re.search(r"1\) \w+ \d+ \w+ \d{4}, \d\d:\d\d", offer["reply"]), offer)
    chat_phone = f"+9197{uuid.uuid4().int % 10**8:08d}"
    question = say(f"1 please, my name is Ravi Kumar and my phone is {chat_phone}")
    check("the assistant asks before booking", question["awaitingConfirmation"], question)
    booked = say("yes")
    appointment = api("GET", f"/appointments/{booked['changedAppointmentId']}", token=reception)
    check("the chat booking is in the calendar", appointment["source"] == "AI_RECEPTIONIST", appointment)
    say(f"Please cancel my appointment, my phone is {chat_phone}")
    say("yes")
    appointment = api("GET", f"/appointments/{appointment['id']}", token=reception)
    check("the chat cancellation is in the calendar", appointment["status"] == "CANCELLED", appointment)
    api("POST", f"{path}/end", token=reception)
    patient_chat(reception)
    demo_patients(admin)
    print("All checks passed")


if __name__ == "__main__":
    main()
