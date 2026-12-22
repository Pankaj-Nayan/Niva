// Adds a chat button to a hospital's website:
//   <script src="https://NIVA-ADDRESS/widget.js" data-hospital="CODE" async></script>
// Optional: data-label="Text of the button". The chat runs in a frame from Niva's address, so the
// website can't read the conversation.
(() => {
  const script = document.currentScript;
  const hospital = script?.dataset.hospital;
  if (!hospital) {
    console.error("Niva chat: data-hospital is missing");
    return;
  }
  const label = script.dataset.label || "Book an appointment";
  const address = new URL(`/chat/${encodeURIComponent(hospital)}`, script.src).href;

  function add() {
    const host = document.createElement("div");
    // A shadow root keeps the website's styles out.
    const root = host.attachShadow({ mode: "open" });
    root.innerHTML = `
      <style>
        :host { position: fixed; right: 16px; bottom: 16px; z-index: 2147483000; }
        button { display: block; margin-left: auto; min-height: 48px; padding: 0 20px; border: 0; border-radius: 6px;
          background: #43297f; color: #fff; font: 600 16px system-ui, sans-serif; cursor: pointer; }
        button:focus-visible { outline: 3px solid #43297f; outline-offset: 3px; }
        iframe { display: block; width: min(400px, calc(100vw - 32px)); height: min(640px, calc(100dvh - 96px));
          margin-bottom: 12px; border: 1px solid #5d5670; border-radius: 6px; background: #fff; }
        [hidden] { display: none; }
      </style>
      <button type="button" aria-expanded="false"></button>`;
    const button = root.querySelector("button");
    button.textContent = label;
    let frame;

    function toggle() {
      if (!frame) {
        frame = document.createElement("iframe");
        frame.src = address;
        frame.title = label;
        frame.allow = "microphone"; // the chat uses it only where Niva's voice option is on
        frame.hidden = true;
        root.insertBefore(frame, button);
      }
      frame.hidden = !frame.hidden; // stays loaded, so the conversation is still there when it is opened again
      button.setAttribute("aria-expanded", String(!frame.hidden));
      button.textContent = frame.hidden ? label : "✕";
      button.setAttribute("aria-label", label);
    }
    button.addEventListener("click", toggle);
    root.addEventListener("keydown", (event) => {
      if (event.key === "Escape" && frame && !frame.hidden) {
        toggle();
      }
    });
    document.body.append(host);
  }

  if (document.body) {
    add();
  } else {
    document.addEventListener("DOMContentLoaded", add);
  }
})();
