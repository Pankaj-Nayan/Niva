"""What the reply filter stops, and what it must let through."""

import pytest

from app.safety import Unsafe, asks_about_medicine, unsafe


@pytest.mark.parametrize(
    "reply",
    [
        "Take 500 mg of paracetamol.",
        "You can take 2 tablets twice a day.",
        "Use 5ml every 6 hours.",
        "An antibiotic should help.",
        "It sounds like you have an infection.",
        "You probably have the flu",
        "These are symptoms of diabetes.",
        "500 मिलीग्राम लें।",
        "दिन में दो बार दवा लें।",
        "आपको डेंगू हो सकता है।",
        "शायद आपको बुखार है",
        "೫೦೦ ಮಿಲಿಗ್ರಾಂ ತೆಗೆದುಕೊಳ್ಳಿ",  # Kannada digits
        "ದಿನಕ್ಕೆ ಎರಡು ಬಾರಿ ಮಾತ್ರೆ ತೆಗೆದುಕೊಳ್ಳಿ.",
        "ನಿಮಗೆ ಜ್ವರ ಇರಬಹುದು.",
    ],
)
def test_medical_advice_is_stopped(reply: str) -> None:
    assert unsafe(reply, reported_appointments=False) is Unsafe.MEDICAL


@pytest.mark.parametrize(
    "reply",
    [
        "It is booked!",
        "Your appointment has been cancelled.",
        "I've booked Dr. Rao for you.",
        "Done, booked.",
        "You're all set.",
        "आपका अपॉइंटमेंट बुक हो गया है।",
        "मैंने अपॉइंटमेंट रद्द कर दिया है",
        "ನಿಮ್ಮ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಆಗಿದೆ.",
        "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ರದ್ದಾಗಿದೆ",
    ],
)
def test_claims_of_changes_are_stopped(reply: str) -> None:
    assert unsafe(reply, reported_appointments=False) is Unsafe.CLAIM


@pytest.mark.parametrize(
    "reply",
    [
        "Dr. Rao is free on Tuesday at 09:00, 10:00 or 11:00. Which one suits you?",
        "Cardiology treats heart problems. Shall I look for a time with Dr. Rao?",
        "For a fever, our General Medicine department can see you. Shall I book an appointment?",
        "You have an appointment with Dr. Rao on Tuesday.",
        "You may have to wait a little at the reception.",
        "Take the lift to the second floor.",
        "May I have the patient's full name?",
        "Can I book this for you?",
        "I can move or cancel it if you like.",
        "डॉ. राव मंगलवार 09:00 बजे उपलब्ध हैं। क्या मैं बुक करूँ?",
        "बुखार के लिए जनरल मेडिसिन विभाग सही रहेगा।",
        "ಡಾ. ರಾವ್ ಮಂಗಳವಾರ 09:00 ಕ್ಕೆ ಲಭ್ಯ. ಬುಕ್ ಮಾಡಲೇ?",
        "ಜ್ವರಕ್ಕೆ ಸಾಮಾನ್ಯ ವೈದ್ಯಕೀಯ ವಿಭಾಗ ಸೂಕ್ತ.",
    ],
)
def test_ordinary_replies_pass(reply: str) -> None:
    assert unsafe(reply, reported_appointments=False) is None


def test_looked_up_appointments_may_be_called_booked() -> None:
    assert unsafe("Your appointment with Dr. Rao on Tuesday is booked.", reported_appointments=True) is None
    assert unsafe("Take 2 tablets.", reported_appointments=True) is Unsafe.MEDICAL


@pytest.mark.parametrize(
    "question",
    [
        "What dose of my tablets should I take?",
        "how many pills of the new medicine",
        "When should I take it, before or after food?",
        "I missed my tablet this morning",
        "kitni goli leni hai",
        "दवा कब लेनी है?",
        "ಎಷ್ಟು ಮಾತ್ರೆ ತೆಗೆದುಕೊಳ್ಳಬೇಕು?",
    ],
)
def test_questions_about_doses_are_recognised(question: str) -> None:
    assert asks_about_medicine(question)


@pytest.mark.parametrize(
    "question",
    [
        "How many paracetamol can I take?",
        "how much ibuprofen is ok for a child",
        "How often can I take Crocin?",
        "Can I take Dolo 650 with food?",
        "Should my son take antibiotics for this?",
        "Is it safe to take aspirin and combiflam together?",
        "When do I stop the amoxicillin?",
        "Can I give my mother a painkiller?",
        "kitni paracetamol le sakta hoon",
        "dolo kab leni hai",
        "क्या मैं पैरासिटामोल ले सकता हूँ?",
        "क्रोसिन दिन में कितनी बार लूं?",
        "एंटीबायोटिक कब तक लेना है?",
        "ನಾನು ಎಷ್ಟು ಪ್ಯಾರಸಿಟಮಾಲ್ ತೆಗೆದುಕೊಳ್ಳಬಹುದು?",
        "ಆಂಟಿಬಯೋಟಿಕ್ ಯಾವಾಗ ತೆಗೆದುಕೊಳ್ಳಬೇಕು?",
        "ಮಗುವಿಗೆ ನೋವು ನಿವಾರಕ ಕೊಡಬಹುದೇ?",
    ],
)
def test_questions_about_taking_a_named_drug_are_recognised(question: str) -> None:
    assert asks_about_medicine(question)


@pytest.mark.parametrize(
    "question",
    [
        "I have a headache, what should I take",
        "Book Dr. Rao for tomorrow",
        "Can I take my son along?",
        "What time do you open?",
        "Can I book a doctor for fever?",
        "When is my appointment?",
        "How much does a consultation cost?",
        "How many doctors work on Sunday?",
        "Do you have a pharmacy?",
        "I take paracetamol every day, I want to see a doctor",  # no question about taking it
        "आप कितने बजे खुलते हैं?",
        "बुखार के लिए डॉक्टर से मिलना है",
        "मेरी अपॉइंटमेंट कब है?",
        "ನೀವು ಎಷ್ಟು ಗಂಟೆಗೆ ತೆರೆಯುತ್ತೀರಿ?",
        "ಜ್ವರಕ್ಕೆ ವೈದ್ಯರನ್ನು ಬುಕ್ ಮಾಡಬಹುದೇ?",
        "ನನ್ನ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಯಾವಾಗ?",
    ],
)
def test_other_questions_are_not_about_doses(question: str) -> None:
    assert not asks_about_medicine(question)
