import type { Language } from "@/lib/api/types";

/** The services shown as the patient's phone, between an explanation and Things to try. */
export type StageService = "talk" | "my-care" | "messages";

/** One step of an example: what to say or do, and what happens then. */
export type ScriptStep = {
  /** What to say, or to do on the page. */
  say: string;
  /** What `say` means in English, where the page is in Hindi or Kannada. */
  meaning?: string;
  then: string;
  /** Whether `say` is words to say, shown in quotes, or something to do. */
  spoken?: boolean;
};
export type Script = { title: string; steps: ScriptStep[] };

export type ServiceTexts = {
  /** The heading of the explanation, where it follows the phone. */
  about: string;
  explain: Record<StageService, string[]>;
  tryTitle: string;
  tryHint: string;
  scripts: Record<StageService, Script[]>;
  /** Under the examples of Talk to Niva. */
  keysNote: string;
  /** The round button on Talk to Niva, and the line under it. */
  call: string;
  callHint: string;
  callFirst: string;
  callAgree: string;
  callBusy: string;
  /** Where calls aren't offered: the button is replaced by this. */
  writeInstead: string;
  /** Under the hospital's name on Talk to Niva. */
  receptionist: string;
  /** Friendly problems, each with a way to try again. */
  unreachable: string;
  chatOffline: string;
};

const ENGLISH: ServiceTexts = {
  about: "How this page works",
  explain: {
    talk: [
      "Niva answers like the hospital's phone line, in Kannada, Hindi or English. Write in the chat, or start a call in the browser.",
      "Staff see each conversation live. If something sounds urgent, Niva stops and a person takes over.",
    ],
    "my-care": [
      "Your appointments, today's token, your medicines and your family, in one place.",
      "A change you make here is checked the same way as one you make with Niva.",
    ],
    messages: [
      "What the hospital sent you about your visits: confirmations, changes and reminders, with how and when each was sent.",
      "If the hospital offers WhatsApp, you can turn it on here.",
    ],
  },
  tryTitle: "Things to try",
  tryHint: "Examples to start with. Open one to see what happens.",
  scripts: {
    talk: [
      {
        title: "Book a check-up",
        steps: [
          { say: "I'd like to book a check-up tomorrow morning.", spoken: true, then: "Niva asks for your name if the hospital doesn't know you yet, and what kind of doctor you need." },
          { say: "A general check-up.", spoken: true, then: "Niva offers free times with a doctor." },
          { say: "The first one.", spoken: true, then: "Niva reads the time back and asks you to confirm. Once it is booked, the visit shows in My Care." },
        ],
      },
      {
        title: "Book for a family member",
        steps: [
          { say: "I want to book for my mother.", spoken: true, then: "Niva asks her name. A parent or a child without a phone of their own is reached through your number." },
          { say: "Her name is Lakshmi Rao.", spoken: true, then: "Niva finds her or adds her to your number, then asks which doctor and offers times." },
          { say: "Yes, book it.", spoken: true, then: "The visit is booked in her name, and the hospital reaches her through your phone." },
        ],
      },
      {
        title: "Something urgent",
        steps: [
          { say: "I have chest pain.", spoken: true, then: "Niva stops at once, shows the emergency number 112 and hands the conversation to the hospital's staff." },
          { say: "On a call, tap Talk to a person.", then: "This asks for a person at any time, also when nothing is urgent." },
        ],
      },
      {
        title: "Ask about timings",
        steps: [
          { say: "When is the OPD open?", spoken: true, then: "Niva answers only from the information the hospital has approved, never from a guess." },
          { say: "Is it open on Sunday?", spoken: true, then: "If the answer is not in that information, Niva says so and offers a call back from the front desk." },
        ],
      },
    ],
    "my-care": [
      {
        title: "Book a check-up",
        steps: [
          { say: "Tap Book an appointment.", then: "Choose a doctor and a free time. The visit shows under Upcoming." },
          { say: "On a visit, tap Change time.", then: "Pick another free time. The old time is freed for someone else." },
        ],
      },
      {
        title: "Book for a family member",
        steps: [
          { say: "Under My family, tap Add a family member.", then: "Give their name and how they are related, and agree that the hospital reaches them through your number. This opens after your first appointment." },
          { say: "Book an appointment and choose them under For.", then: "The visit is booked in their name." },
        ],
      },
      {
        title: "Something urgent",
        steps: [
          { say: "Don't wait for an appointment: call 112.", then: "My Care is for planned visits. In Talk to Niva, saying what is wrong, such as chest pain, brings in the hospital's staff." },
        ],
      },
      {
        title: "Ask about timings",
        steps: [
          { say: "On the day of your visit, watch Your token.", then: "It shows how many patients are before you, and tells you when it is your turn." },
        ],
      },
    ],
    messages: [
      {
        title: "Book a check-up",
        steps: [
          { say: "Book a visit in Talk to Niva or My Care, then come back here.", then: "The confirmation is listed under the visit, with how and when it was sent." },
        ],
      },
      {
        title: "Book for a family member",
        steps: [
          { say: "Book for a family member in My Care.", then: "The hospital reaches them through your number, so their confirmations and reminders come to your phone." },
        ],
      },
      {
        title: "Something urgent",
        steps: [
          { say: "Don't write about an emergency here: call 112.", then: "These are messages from the hospital about your visits. For something urgent, call 112, or say it in Talk to Niva and staff take over." },
        ],
      },
      {
        title: "Ask about timings",
        steps: [
          { say: "Look for the reminder before your visit.", then: "The hospital reminds you before the visit. A message that could not be sent is marked, so you know to check the time yourself." },
        ],
      },
    ],
  },
  keysNote: "On a call, the buttons Repeat and Talk to a person work at any time.",
  call: "Start a call with Niva",
  callHint: "Speak in Kannada, Hindi or English. Your browser asks to use the microphone.",
  callFirst: "First confirm your phone number below. Then you can call.",
  callAgree: "First agree below to talk with the assistant. Then you can call.",
  callBusy: "On a call with Niva",
  writeInstead: "Write to Niva in the chat below.",
  receptionist: "Niva, the hospital's receptionist",
  unreachable: "Niva can't reach the hospital's server right now. Check your internet connection and try again.",
  chatOffline: "The chat is offline for a moment. Nothing is lost: try again in a little while.",
};

const HINDI: ServiceTexts = {
  about: "यह पेज कैसे काम करता है",
  explain: {
    talk: [
      "Niva अस्पताल की फ़ोन लाइन की तरह कन्नड़, हिंदी या अंग्रेज़ी में जवाब देती है। चैट में लिखें, या ब्राउज़र में कॉल शुरू करें।",
      "स्टाफ़ हर बातचीत को उसी समय देखता है। कुछ भी गंभीर लगे तो Niva रुक जाती है और कोई व्यक्ति बात संभालता है।",
    ],
    "my-care": [
      "आपके अपॉइंटमेंट, आज का टोकन, आपकी दवाएँ और आपका परिवार, एक ही जगह।",
      "यहाँ किया गया बदलाव उसी तरह जाँचा जाता है जैसे Niva के साथ किया गया बदलाव।",
    ],
    messages: [
      "आपकी विज़िट के बारे में अस्पताल ने जो भेजा: पुष्टि, बदलाव और याद दिलाने वाले संदेश, और हर संदेश कैसे और कब भेजा गया।",
      "अगर अस्पताल WhatsApp देता है, तो आप उसे यहाँ चालू कर सकते हैं।",
    ],
  },
  tryTitle: "ये आज़माएँ",
  tryHint: "शुरुआत के लिए उदाहरण। कोई एक खोलकर देखें कि क्या होता है।",
  scripts: {
    talk: [
      {
        title: "जाँच बुक करें",
        steps: [
          { say: "कल सुबह जाँच के लिए बुक करना है।", meaning: "I'd like to book a check-up tomorrow morning.", spoken: true, then: "अगर अस्पताल आपको अभी नहीं जानता तो Niva आपका नाम पूछती है, और यह भी कि किस तरह के डॉक्टर चाहिए।" },
          { say: "सामान्य जाँच।", meaning: "A general check-up.", spoken: true, then: "Niva डॉक्टर के खाली समय बताती है।" },
          { say: "पहला वाला।", meaning: "The first one.", spoken: true, then: "Niva समय दोहराकर पुष्टि माँगती है। बुक होने पर विज़िट मेरी देखभाल में दिखती है।" },
        ],
      },
      {
        title: "परिवार के सदस्य के लिए बुक करें",
        steps: [
          { say: "मुझे अपनी माँ के लिए बुक करना है।", meaning: "I want to book for my mother.", spoken: true, then: "Niva उनका नाम पूछती है। जिन माता-पिता या बच्चों का अपना फ़ोन नहीं है, उनसे आपके नंबर पर संपर्क होता है।" },
          { say: "उनका नाम लक्ष्मी राव है।", meaning: "Her name is Lakshmi Rao.", spoken: true, then: "Niva उन्हें ढूँढती है या आपके नंबर से जोड़ती है, फिर डॉक्टर पूछकर समय बताती है।" },
          { say: "हाँ, बुक कर दीजिए।", meaning: "Yes, book it.", spoken: true, then: "विज़िट उनके नाम पर बुक होती है, और अस्पताल आपके फ़ोन से उनसे संपर्क करता है।" },
        ],
      },
      {
        title: "कुछ गंभीर",
        steps: [
          { say: "मेरे सीने में दर्द है।", meaning: "I have chest pain.", spoken: true, then: "Niva तुरंत रुकती है, आपातकालीन नंबर 112 दिखाती है और बातचीत अस्पताल के स्टाफ़ को सौंप देती है।" },
          { say: "कॉल पर, किसी व्यक्ति से बात करें दबाएँ।", then: "इससे कभी भी किसी व्यक्ति को बुलाया जा सकता है, तब भी जब कुछ गंभीर न हो।" },
        ],
      },
      {
        title: "समय के बारे में पूछें",
        steps: [
          { say: "ओपीडी कब खुलती है?", meaning: "When is the OPD open?", spoken: true, then: "Niva सिर्फ़ अस्पताल की मंज़ूर की हुई जानकारी से जवाब देती है, अंदाज़े से कभी नहीं।" },
          { say: "क्या रविवार को खुली है?", meaning: "Is it open on Sunday?", spoken: true, then: "अगर जवाब उस जानकारी में नहीं है, तो Niva यह बताती है और रिसेप्शन से वापस कॉल की पेशकश करती है।" },
        ],
      },
    ],
    "my-care": [
      {
        title: "जाँच बुक करें",
        steps: [
          { say: "अपॉइंटमेंट बुक करें दबाएँ।", then: "डॉक्टर और खाली समय चुनें। विज़िट आने वाले के नीचे दिखती है।" },
          { say: "किसी विज़िट पर समय बदलें दबाएँ।", then: "दूसरा खाली समय चुनें। पुराना समय किसी और के लिए खाली हो जाता है।" },
        ],
      },
      {
        title: "परिवार के सदस्य के लिए बुक करें",
        steps: [
          { say: "मेरा परिवार में, परिवार का सदस्य जोड़ें दबाएँ।", then: "उनका नाम और रिश्ता लिखें, और सहमति दें कि अस्पताल आपके नंबर से उनसे संपर्क करे। यह आपके पहले अपॉइंटमेंट के बाद खुलता है।" },
          { say: "अपॉइंटमेंट बुक करें और किसके लिए में उन्हें चुनें।", then: "विज़िट उनके नाम पर बुक होती है।" },
        ],
      },
      {
        title: "कुछ गंभीर",
        steps: [
          { say: "अपॉइंटमेंट का इंतज़ार न करें: 112 पर कॉल करें।", then: "मेरी देखभाल तय विज़िट के लिए है। Niva से बात करें में, क्या तकलीफ़ है बताने पर, जैसे सीने में दर्द, अस्पताल का स्टाफ़ जुड़ता है।" },
        ],
      },
      {
        title: "समय के बारे में पूछें",
        steps: [
          { say: "विज़िट के दिन आपका टोकन देखते रहें।", then: "इसमें दिखता है कि आपसे पहले कितने मरीज़ हैं, और आपकी बारी आने पर बताता है।" },
        ],
      },
    ],
    messages: [
      {
        title: "जाँच बुक करें",
        steps: [
          { say: "Niva से बात करें या मेरी देखभाल में विज़िट बुक करें, फिर यहाँ लौटें।", then: "पुष्टि उस विज़िट के नीचे दिखती है, साथ में कि वह कैसे और कब भेजी गई।" },
        ],
      },
      {
        title: "परिवार के सदस्य के लिए बुक करें",
        steps: [
          { say: "मेरी देखभाल में परिवार के सदस्य के लिए बुक करें।", then: "अस्पताल आपके नंबर से उनसे संपर्क करता है, इसलिए उनकी पुष्टि और याद दिलाने वाले संदेश आपके फ़ोन पर आते हैं।" },
        ],
      },
      {
        title: "कुछ गंभीर",
        steps: [
          { say: "आपात स्थिति के बारे में यहाँ न लिखें: 112 पर कॉल करें।", then: "ये आपकी विज़िट के बारे में अस्पताल के संदेश हैं। गंभीर बात के लिए 112 पर कॉल करें, या Niva से बात करें में बताएँ, स्टाफ़ बात संभालेगा।" },
        ],
      },
      {
        title: "समय के बारे में पूछें",
        steps: [
          { say: "विज़िट से पहले का याद दिलाने वाला संदेश देखें।", then: "अस्पताल विज़िट से पहले याद दिलाता है। जो संदेश नहीं भेजा जा सका, उस पर निशान होता है, ताकि आप समय ख़ुद जाँच लें।" },
        ],
      },
    ],
  },
  keysNote: "कॉल पर, फिर से सुनाएँ और किसी व्यक्ति से बात करें बटन कभी भी काम करते हैं।",
  call: "Niva को कॉल करें",
  callHint: "कन्नड़, हिंदी या अंग्रेज़ी में बोलें। आपका ब्राउज़र माइक्रोफ़ोन की अनुमति माँगेगा।",
  callFirst: "पहले नीचे अपना फ़ोन नंबर पुष्टि करें। फिर आप कॉल कर सकते हैं।",
  callAgree: "पहले नीचे सहायक से बात करने की सहमति दें। फिर आप कॉल कर सकते हैं।",
  callBusy: "Niva के साथ कॉल पर",
  writeInstead: "नीचे चैट में Niva को लिखें।",
  receptionist: "अस्पताल की रिसेप्शनिस्ट Niva",
  unreachable: "Niva अभी अस्पताल के सर्वर तक नहीं पहुँच पा रही है। अपना इंटरनेट कनेक्शन देखें और फिर कोशिश करें।",
  chatOffline: "चैट थोड़ी देर के लिए बंद है। कुछ भी खोया नहीं है: थोड़ी देर में फिर कोशिश करें।",
};

const KANNADA: ServiceTexts = {
  about: "ಈ ಪುಟ ಹೇಗೆ ಕೆಲಸ ಮಾಡುತ್ತದೆ",
  explain: {
    talk: [
      "Niva ಆಸ್ಪತ್ರೆಯ ಫೋನ್ ಲೈನ್‌ನಂತೆ ಕನ್ನಡ, ಹಿಂದಿ ಅಥವಾ ಇಂಗ್ಲಿಷ್‌ನಲ್ಲಿ ಉತ್ತರಿಸುತ್ತಾರೆ. ಚಾಟ್‌ನಲ್ಲಿ ಬರೆಯಿರಿ, ಅಥವಾ ಬ್ರೌಸರ್‌ನಲ್ಲೇ ಕರೆ ಆರಂಭಿಸಿ.",
      "ಸಿಬ್ಬಂದಿ ಪ್ರತಿ ಸಂಭಾಷಣೆಯನ್ನು ಅದೇ ಸಮಯದಲ್ಲಿ ನೋಡುತ್ತಾರೆ. ಏನಾದರೂ ತುರ್ತು ಎನಿಸಿದರೆ Niva ನಿಲ್ಲಿಸುತ್ತಾರೆ ಮತ್ತು ಒಬ್ಬ ವ್ಯಕ್ತಿ ಮುಂದುವರಿಸುತ್ತಾರೆ.",
    ],
    "my-care": [
      "ನಿಮ್ಮ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್‌ಗಳು, ಇಂದಿನ ಟೋಕನ್, ನಿಮ್ಮ ಔಷಧಿಗಳು ಮತ್ತು ನಿಮ್ಮ ಕುಟುಂಬ, ಒಂದೇ ಕಡೆ.",
      "ಇಲ್ಲಿ ಮಾಡುವ ಬದಲಾವಣೆಯನ್ನು Niva ಜೊತೆ ಮಾಡಿದ ಬದಲಾವಣೆಯಂತೆಯೇ ಪರಿಶೀಲಿಸಲಾಗುತ್ತದೆ.",
    ],
    messages: [
      "ನಿಮ್ಮ ಭೇಟಿಗಳ ಬಗ್ಗೆ ಆಸ್ಪತ್ರೆ ಕಳುಹಿಸಿದ್ದು: ದೃಢೀಕರಣ, ಬದಲಾವಣೆ ಮತ್ತು ನೆನಪಿನ ಸಂದೇಶಗಳು, ಪ್ರತಿಯೊಂದನ್ನು ಹೇಗೆ ಮತ್ತು ಯಾವಾಗ ಕಳುಹಿಸಲಾಯಿತು ಎಂಬುದರೊಂದಿಗೆ.",
      "ಆಸ್ಪತ್ರೆ WhatsApp ನೀಡಿದರೆ, ನೀವು ಅದನ್ನು ಇಲ್ಲಿ ಆನ್ ಮಾಡಬಹುದು.",
    ],
  },
  tryTitle: "ಪ್ರಯತ್ನಿಸಿ ನೋಡಿ",
  tryHint: "ಆರಂಭಿಸಲು ಉದಾಹರಣೆಗಳು. ಏನಾಗುತ್ತದೆ ಎಂದು ನೋಡಲು ಒಂದನ್ನು ತೆರೆಯಿರಿ.",
  scripts: {
    talk: [
      {
        title: "ತಪಾಸಣೆ ಬುಕ್ ಮಾಡಿ",
        steps: [
          { say: "ನಾಳೆ ಬೆಳಿಗ್ಗೆ ತಪಾಸಣೆಗೆ ಬುಕ್ ಮಾಡಬೇಕು.", meaning: "I'd like to book a check-up tomorrow morning.", spoken: true, then: "ಆಸ್ಪತ್ರೆಗೆ ನೀವು ಇನ್ನೂ ಪರಿಚಿತರಲ್ಲದಿದ್ದರೆ Niva ನಿಮ್ಮ ಹೆಸರು ಕೇಳುತ್ತಾರೆ, ಮತ್ತು ಯಾವ ರೀತಿಯ ವೈದ್ಯರು ಬೇಕು ಎಂದು ಕೇಳುತ್ತಾರೆ." },
          { say: "ಸಾಮಾನ್ಯ ತಪಾಸಣೆ.", meaning: "A general check-up.", spoken: true, then: "Niva ವೈದ್ಯರ ಖಾಲಿ ಸಮಯಗಳನ್ನು ತಿಳಿಸುತ್ತಾರೆ." },
          { say: "ಮೊದಲನೆಯದು.", meaning: "The first one.", spoken: true, then: "Niva ಸಮಯವನ್ನು ಮತ್ತೆ ಹೇಳಿ ಖಚಿತಪಡಿಸಲು ಕೇಳುತ್ತಾರೆ. ಬುಕ್ ಆದ ನಂತರ ಭೇಟಿ ನನ್ನ ಆರೈಕೆಯಲ್ಲಿ ಕಾಣುತ್ತದೆ." },
        ],
      },
      {
        title: "ಕುಟುಂಬದ ಸದಸ್ಯರಿಗೆ ಬುಕ್ ಮಾಡಿ",
        steps: [
          { say: "ನನ್ನ ಅಮ್ಮನಿಗೆ ಬುಕ್ ಮಾಡಬೇಕು.", meaning: "I want to book for my mother.", spoken: true, then: "Niva ಅವರ ಹೆಸರು ಕೇಳುತ್ತಾರೆ. ಸ್ವಂತ ಫೋನ್ ಇಲ್ಲದ ತಂದೆ-ತಾಯಿ ಅಥವಾ ಮಕ್ಕಳನ್ನು ನಿಮ್ಮ ನಂಬರ್ ಮೂಲಕ ಸಂಪರ್ಕಿಸಲಾಗುತ್ತದೆ." },
          { say: "ಅವರ ಹೆಸರು ಲಕ್ಷ್ಮಿ ರಾವ್.", meaning: "Her name is Lakshmi Rao.", spoken: true, then: "Niva ಅವರನ್ನು ಹುಡುಕುತ್ತಾರೆ ಅಥವಾ ನಿಮ್ಮ ನಂಬರ್‌ಗೆ ಸೇರಿಸುತ್ತಾರೆ, ನಂತರ ವೈದ್ಯರನ್ನು ಕೇಳಿ ಸಮಯಗಳನ್ನು ತಿಳಿಸುತ್ತಾರೆ." },
          { say: "ಹೌದು, ಬುಕ್ ಮಾಡಿ.", meaning: "Yes, book it.", spoken: true, then: "ಭೇಟಿ ಅವರ ಹೆಸರಿನಲ್ಲಿ ಬುಕ್ ಆಗುತ್ತದೆ, ಮತ್ತು ಆಸ್ಪತ್ರೆ ನಿಮ್ಮ ಫೋನ್ ಮೂಲಕ ಅವರನ್ನು ಸಂಪರ್ಕಿಸುತ್ತದೆ." },
        ],
      },
      {
        title: "ಏನಾದರೂ ತುರ್ತು",
        steps: [
          { say: "ನನಗೆ ಎದೆ ನೋವು ಇದೆ.", meaning: "I have chest pain.", spoken: true, then: "Niva ತಕ್ಷಣ ನಿಲ್ಲಿಸುತ್ತಾರೆ, ತುರ್ತು ಸಂಖ್ಯೆ 112 ತೋರಿಸುತ್ತಾರೆ ಮತ್ತು ಸಂಭಾಷಣೆಯನ್ನು ಆಸ್ಪತ್ರೆಯ ಸಿಬ್ಬಂದಿಗೆ ಒಪ್ಪಿಸುತ್ತಾರೆ." },
          { say: "ಕರೆಯಲ್ಲಿ, ಒಬ್ಬ ವ್ಯಕ್ತಿಯೊಂದಿಗೆ ಮಾತನಾಡಿ ಒತ್ತಿ.", then: "ಇದರಿಂದ ಯಾವಾಗ ಬೇಕಾದರೂ ಒಬ್ಬ ವ್ಯಕ್ತಿಯನ್ನು ಕರೆಯಬಹುದು, ತುರ್ತು ಇಲ್ಲದಿದ್ದಾಗಲೂ." },
        ],
      },
      {
        title: "ಸಮಯದ ಬಗ್ಗೆ ಕೇಳಿ",
        steps: [
          { say: "ಒಪಿಡಿ ಯಾವಾಗ ತೆರೆದಿರುತ್ತದೆ?", meaning: "When is the OPD open?", spoken: true, then: "Niva ಆಸ್ಪತ್ರೆ ಒಪ್ಪಿದ ಮಾಹಿತಿಯಿಂದ ಮಾತ್ರ ಉತ್ತರಿಸುತ್ತಾರೆ, ಊಹೆಯಿಂದ ಎಂದಿಗೂ ಅಲ್ಲ." },
          { say: "ಭಾನುವಾರ ತೆರೆದಿರುತ್ತದೆಯೇ?", meaning: "Is it open on Sunday?", spoken: true, then: "ಉತ್ತರ ಆ ಮಾಹಿತಿಯಲ್ಲಿ ಇಲ್ಲದಿದ್ದರೆ, Niva ಅದನ್ನು ತಿಳಿಸಿ ಸ್ವಾಗತ ವಿಭಾಗದಿಂದ ಮರಳಿ ಕರೆ ನೀಡುತ್ತಾರೆ." },
        ],
      },
    ],
    "my-care": [
      {
        title: "ತಪಾಸಣೆ ಬುಕ್ ಮಾಡಿ",
        steps: [
          { say: "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಮಾಡಿ ಒತ್ತಿ.", then: "ವೈದ್ಯರು ಮತ್ತು ಖಾಲಿ ಸಮಯವನ್ನು ಆರಿಸಿ. ಭೇಟಿ ಮುಂಬರುವವು ಅಡಿಯಲ್ಲಿ ಕಾಣುತ್ತದೆ." },
          { say: "ಒಂದು ಭೇಟಿಯಲ್ಲಿ ಸಮಯ ಬದಲಾಯಿಸಿ ಒತ್ತಿ.", then: "ಬೇರೆ ಖಾಲಿ ಸಮಯ ಆರಿಸಿ. ಹಳೆಯ ಸಮಯ ಬೇರೆಯವರಿಗೆ ಖಾಲಿಯಾಗುತ್ತದೆ." },
        ],
      },
      {
        title: "ಕುಟುಂಬದ ಸದಸ್ಯರಿಗೆ ಬುಕ್ ಮಾಡಿ",
        steps: [
          { say: "ನನ್ನ ಕುಟುಂಬದಲ್ಲಿ, ಕುಟುಂಬದ ಸದಸ್ಯರನ್ನು ಸೇರಿಸಿ ಒತ್ತಿ.", then: "ಅವರ ಹೆಸರು ಮತ್ತು ಸಂಬಂಧ ನೀಡಿ, ಆಸ್ಪತ್ರೆ ನಿಮ್ಮ ನಂಬರ್ ಮೂಲಕ ಅವರನ್ನು ಸಂಪರ್ಕಿಸಲು ಒಪ್ಪಿಗೆ ನೀಡಿ. ಇದು ನಿಮ್ಮ ಮೊದಲ ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ನಂತರ ತೆರೆಯುತ್ತದೆ." },
          { say: "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್ ಬುಕ್ ಮಾಡಿ, ಯಾರಿಗಾಗಿ ಎಂಬಲ್ಲಿ ಅವರನ್ನು ಆರಿಸಿ.", then: "ಭೇಟಿ ಅವರ ಹೆಸರಿನಲ್ಲಿ ಬುಕ್ ಆಗುತ್ತದೆ." },
        ],
      },
      {
        title: "ಏನಾದರೂ ತುರ್ತು",
        steps: [
          { say: "ಅಪಾಯಿಂಟ್‌ಮೆಂಟ್‌ಗಾಗಿ ಕಾಯಬೇಡಿ: 112ಕ್ಕೆ ಕರೆ ಮಾಡಿ.", then: "ನನ್ನ ಆರೈಕೆ ಯೋಜಿತ ಭೇಟಿಗಳಿಗಾಗಿ. Niva ಜೊತೆ ಮಾತನಾಡಿಯಲ್ಲಿ, ಎದೆ ನೋವಿನಂತಹ ತೊಂದರೆಯನ್ನು ಹೇಳಿದರೆ ಆಸ್ಪತ್ರೆಯ ಸಿಬ್ಬಂದಿ ಸೇರುತ್ತಾರೆ." },
        ],
      },
      {
        title: "ಸಮಯದ ಬಗ್ಗೆ ಕೇಳಿ",
        steps: [
          { say: "ಭೇಟಿಯ ದಿನ ನಿಮ್ಮ ಟೋಕನ್ ಗಮನಿಸಿ.", then: "ನಿಮಗಿಂತ ಮೊದಲು ಎಷ್ಟು ರೋಗಿಗಳಿದ್ದಾರೆ ಎಂದು ತೋರಿಸುತ್ತದೆ, ಮತ್ತು ನಿಮ್ಮ ಸರದಿ ಬಂದಾಗ ತಿಳಿಸುತ್ತದೆ." },
        ],
      },
    ],
    messages: [
      {
        title: "ತಪಾಸಣೆ ಬುಕ್ ಮಾಡಿ",
        steps: [
          { say: "Niva ಜೊತೆ ಮಾತನಾಡಿ ಅಥವಾ ನನ್ನ ಆರೈಕೆಯಲ್ಲಿ ಭೇಟಿ ಬುಕ್ ಮಾಡಿ, ನಂತರ ಇಲ್ಲಿಗೆ ಬನ್ನಿ.", then: "ದೃಢೀಕರಣ ಆ ಭೇಟಿಯ ಕೆಳಗೆ ಕಾಣುತ್ತದೆ, ಅದನ್ನು ಹೇಗೆ ಮತ್ತು ಯಾವಾಗ ಕಳುಹಿಸಲಾಯಿತು ಎಂಬುದರೊಂದಿಗೆ." },
        ],
      },
      {
        title: "ಕುಟುಂಬದ ಸದಸ್ಯರಿಗೆ ಬುಕ್ ಮಾಡಿ",
        steps: [
          { say: "ನನ್ನ ಆರೈಕೆಯಲ್ಲಿ ಕುಟುಂಬದ ಸದಸ್ಯರಿಗೆ ಬುಕ್ ಮಾಡಿ.", then: "ಆಸ್ಪತ್ರೆ ನಿಮ್ಮ ನಂಬರ್ ಮೂಲಕ ಅವರನ್ನು ಸಂಪರ್ಕಿಸುತ್ತದೆ, ಹಾಗಾಗಿ ಅವರ ದೃಢೀಕರಣ ಮತ್ತು ನೆನಪಿನ ಸಂದೇಶಗಳು ನಿಮ್ಮ ಫೋನ್‌ಗೆ ಬರುತ್ತವೆ." },
        ],
      },
      {
        title: "ಏನಾದರೂ ತುರ್ತು",
        steps: [
          { say: "ತುರ್ತು ವಿಷಯವನ್ನು ಇಲ್ಲಿ ಬರೆಯಬೇಡಿ: 112ಕ್ಕೆ ಕರೆ ಮಾಡಿ.", then: "ಇವು ನಿಮ್ಮ ಭೇಟಿಗಳ ಬಗ್ಗೆ ಆಸ್ಪತ್ರೆಯ ಸಂದೇಶಗಳು. ತುರ್ತು ವಿಷಯಕ್ಕೆ 112ಕ್ಕೆ ಕರೆ ಮಾಡಿ, ಅಥವಾ Niva ಜೊತೆ ಮಾತನಾಡಿಯಲ್ಲಿ ಹೇಳಿ, ಸಿಬ್ಬಂದಿ ಮುಂದುವರಿಸುತ್ತಾರೆ." },
        ],
      },
      {
        title: "ಸಮಯದ ಬಗ್ಗೆ ಕೇಳಿ",
        steps: [
          { say: "ಭೇಟಿಗೆ ಮೊದಲು ಬರುವ ನೆನಪಿನ ಸಂದೇಶ ನೋಡಿ.", then: "ಆಸ್ಪತ್ರೆ ಭೇಟಿಗೆ ಮೊದಲು ನೆನಪಿಸುತ್ತದೆ. ಕಳುಹಿಸಲಾಗದ ಸಂದೇಶವನ್ನು ಗುರುತಿಸಲಾಗುತ್ತದೆ, ಹಾಗಾಗಿ ಸಮಯವನ್ನು ನೀವೇ ಪರಿಶೀಲಿಸಬಹುದು." },
        ],
      },
    ],
  },
  keysNote: "ಕರೆಯಲ್ಲಿ, ಮತ್ತೆ ಹೇಳಿ ಮತ್ತು ಒಬ್ಬ ವ್ಯಕ್ತಿಯೊಂದಿಗೆ ಮಾತನಾಡಿ ಬಟನ್‌ಗಳು ಯಾವಾಗ ಬೇಕಾದರೂ ಕೆಲಸ ಮಾಡುತ್ತವೆ.",
  call: "Niva ಜೊತೆ ಕರೆ ಆರಂಭಿಸಿ",
  callHint: "ಕನ್ನಡ, ಹಿಂದಿ ಅಥವಾ ಇಂಗ್ಲಿಷ್‌ನಲ್ಲಿ ಮಾತನಾಡಿ. ನಿಮ್ಮ ಬ್ರೌಸರ್ ಮೈಕ್ರೊಫೋನ್ ಬಳಸಲು ಅನುಮತಿ ಕೇಳುತ್ತದೆ.",
  callFirst: "ಮೊದಲು ಕೆಳಗೆ ನಿಮ್ಮ ಫೋನ್ ನಂಬರ್ ದೃಢೀಕರಿಸಿ. ನಂತರ ಕರೆ ಮಾಡಬಹುದು.",
  callAgree: "ಮೊದಲು ಕೆಳಗೆ ಸಹಾಯಕರೊಂದಿಗೆ ಮಾತನಾಡಲು ಒಪ್ಪಿಗೆ ನೀಡಿ. ನಂತರ ಕರೆ ಮಾಡಬಹುದು.",
  callBusy: "Niva ಜೊತೆ ಕರೆಯಲ್ಲಿದ್ದೀರಿ",
  writeInstead: "ಕೆಳಗಿನ ಚಾಟ್‌ನಲ್ಲಿ Niva ಗೆ ಬರೆಯಿರಿ.",
  receptionist: "ಆಸ್ಪತ್ರೆಯ ಸ್ವಾಗತಕಾರರು Niva",
  unreachable: "Niva ಈಗ ಆಸ್ಪತ್ರೆಯ ಸರ್ವರ್ ಅನ್ನು ತಲುಪಲು ಆಗುತ್ತಿಲ್ಲ. ನಿಮ್ಮ ಇಂಟರ್ನೆಟ್ ಸಂಪರ್ಕ ಪರಿಶೀಲಿಸಿ ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.",
  chatOffline: "ಚಾಟ್ ಸ್ವಲ್ಪ ಹೊತ್ತು ಲಭ್ಯವಿಲ್ಲ. ಏನೂ ಕಳೆದುಹೋಗಿಲ್ಲ: ಸ್ವಲ್ಪ ಸಮಯದ ನಂತರ ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.",
};

export const SERVICE_TEXTS: Record<Language, ServiceTexts> = { ENGLISH, HINDI, KANNADA };
