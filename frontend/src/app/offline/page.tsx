import type { Metadata } from "next";

export const metadata: Metadata = { title: "Offline" };

/** Kept by the patient app's service worker, for a page it opens without a network and hasn't kept. */
export default function OfflinePage() {
  return (
    <main className="mx-auto grid max-w-2xl gap-4 p-6">
      <h1 className="text-2xl">No connection</h1>
      <p>This page needs the internet. Try again when you are online. In an emergency, call 112.</p>
      <p lang="hi">इस पेज के लिए इंटरनेट चाहिए। ऑनलाइन होने पर फिर से कोशिश करें। आपात स्थिति में 112 पर कॉल करें।</p>
      <p lang="kn">ಈ ಪುಟಕ್ಕೆ ಇಂಟರ್ನೆಟ್ ಬೇಕು. ಆನ್‌ಲೈನ್ ಆದಾಗ ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ. ತುರ್ತು ಸಂದರ್ಭದಲ್ಲಿ 112 ಗೆ ಕರೆ ಮಾಡಿ.</p>
    </main>
  );
}
