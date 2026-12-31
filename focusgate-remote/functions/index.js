// When the child creates an "open app" request, push a notification to the
// parent's registered devices. Deploy with: firebase deploy --only functions
// (requires the Firebase Blaze plan, which has a free monthly allowance).
const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");

initializeApp();

exports.notifyParentOnRequest = onDocumentCreated(
  "families/{fid}/devices/{did}/requests/{rid}",
  async (event) => {
    const req = event.data && event.data.data();
    if (!req || req.state !== "pending") return;

    const fid = event.params.fid;
    const db = getFirestore();
    const tokensSnap = await db.collection(`families/${fid}/push`).get();
    const tokens = tokensSnap.docs.map((d) => d.data().token).filter(Boolean);
    if (!tokens.length) return;

    const label = req.label || req.pkg || "một ứng dụng";
    const res = await getMessaging().sendEachForMulticast({
      tokens,
      notification: {
        title: "Yêu cầu mở app",
        body: `${label} · ${req.minutes} phút — bấm để duyệt`,
      },
      webpush: { fcmOptions: { link: "/index.html" } },
    });

    // Remove tokens that are no longer valid.
    const dead = [];
    res.responses.forEach((r, i) => {
      if (!r.success) dead.push(tokensSnap.docs[i].ref.delete());
    });
    await Promise.all(dead);
  }
);
