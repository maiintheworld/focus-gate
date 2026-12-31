// Registers for push on the parent's iPhone (PWA). On iOS this works only when the
// page is installed to the Home Screen (Add to Home Screen) on iOS 16.4+.
import { getMessaging, getToken, onMessage }
  from "https://www.gstatic.com/firebasejs/10.12.2/firebase-messaging.js";
import { doc, setDoc, serverTimestamp }
  from "https://www.gstatic.com/firebasejs/10.12.2/firebase-firestore.js";

export async function startPush(fbApp, db, fid, uid) {
  const cfg = window.FIREBASE_CONFIG || {};
  const vapid = window.FG_VAPID_KEY;
  if (!vapid || !("serviceWorker" in navigator) || !("Notification" in window)) return;
  try {
    const perm = await Notification.requestPermission();
    if (perm !== "granted") return;
    // Pass the config to the SW via query so it can init Firebase there.
    const q = new URLSearchParams({
      apiKey: cfg.apiKey || "", authDomain: cfg.authDomain || "", projectId: cfg.projectId || "",
      messagingSenderId: cfg.messagingSenderId || "", appId: cfg.appId || "",
    }).toString();
    const reg = await navigator.serviceWorker.register("firebase-messaging-sw.js?" + q);
    const messaging = getMessaging(fbApp);
    const token = await getToken(messaging, { vapidKey: vapid, serviceWorkerRegistration: reg });
    if (token) {
      await setDoc(doc(db, "families", fid, "push", uid),
        { token, updatedAt: serverTimestamp() }, { merge: true });
    }
    // Foreground messages: show a notification while the dashboard is open.
    onMessage(messaging, (payload) => {
      const n = payload.notification || {};
      new Notification(n.title || "Focus Gate", { body: n.body || "", icon: "icon-192.png" });
    });
  } catch (e) {
    console.warn("push setup skipped:", e.message);
  }
}
