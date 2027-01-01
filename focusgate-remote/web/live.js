// Live mode: connects the dashboard to your Firebase project.
// Loaded only when firebase-config.js is present and ?demo=1 is absent.
import { initializeApp } from "https://www.gstatic.com/firebasejs/10.12.2/firebase-app.js";
import {
  getAuth, GoogleAuthProvider, signInWithPopup, signInWithRedirect,
  getRedirectResult, onAuthStateChanged, signOut,
} from "https://www.gstatic.com/firebasejs/10.12.2/firebase-auth.js";
import {
  getFirestore, doc, collection, getDoc, getDocs, setDoc, updateDoc,
  onSnapshot, query, where, serverTimestamp,
} from "https://www.gstatic.com/firebasejs/10.12.2/firebase-firestore.js";
import { startPush } from "./push.js";

const CFG = window.FIREBASE_CONFIG;
const FID = window.FG_FAMILY_ID || "family-1";
const fb = initializeApp(CFG);
const auth = getAuth(fb);
const db = getFirestore(fb);
const appEl = document.getElementById("app");

const famRef = () => doc(db, "families", FID);
const memberRef = (uid) => doc(db, "families", FID, "members", uid);
const devRef = (did) => doc(db, "families", FID, "devices", did);

export function start(render) {
  getRedirectResult(auth).catch(() => {});
  onAuthStateChanged(auth, async (user) => {
    if (!user) return showLogin();
    try {
      await ensureParent(user);
      await run(render);
      startPush(fb, db, FID, user.uid);
    } catch (e) {
      appEl.innerHTML = "";
      const p = document.createElement("p");
      p.className = "empty";
      p.textContent = "Lỗi: " + e.message + " — kiểm tra quyền/parent hoặc luật Firestore.";
      appEl.appendChild(p);
    }
  });
}

function showLogin() {
  appEl.innerHTML =
    '<div class="login"><div class="card"><h2>Đăng nhập</h2>' +
    '<p class="muted">Chỉ phụ huynh đã được thêm mới vào được.</p>' +
    '<button class="btn" id="gl">Đăng nhập bằng Google</button></div></div>';
  document.getElementById("gl").onclick = () => {
    const p = new GoogleAuthProvider();
    signInWithPopup(auth, p).catch(() => signInWithRedirect(auth, p));
  };
}

// Make sure this user is a parent of the family (bootstrap the first one).
async function ensureParent(user) {
  // Do NOT read first: the rules only let a parent read the family/member docs, and
  // during bootstrap this user is not a parent yet, so a read would be denied.
  // Writing is idempotent: first run creates (createdBy == uid), later runs update
  // (allowed because the member doc now makes this user a parent).
  await setDoc(famRef(), { createdBy: user.uid, createdAt: serverTimestamp() }, { merge: true });
  await setDoc(memberRef(user.uid), { role: "parent", email: user.email || "" }, { merge: true });
}

async function firstDeviceId() {
  const snap = await getDocs(collection(db, "families", FID, "devices"));
  return snap.empty ? null : snap.docs[0].id;
}

async function run(render) {
  const did = await firstDeviceId();
  if (!did) {
    appEl.innerHTML =
      '<div class="card"><h2>Chưa ghép thiết bị</h2>' +
      '<p class="muted">Mở app Focus Gate trên máy con, lấy mã ghép đôi rồi nhập vào đây.</p></div>';
    return pairingUI(render);
  }
  const state = {
    device: { name: "Thiết bị", gateOn: false, updatedAt: Date.now(), openAllUntil: 0 },
    allowed: [], passes: [], requests: [], allApps: [], usageToday: [], usageWeek: [],
  };
  const api = makeApi(did);
  const paint = () => render(state, api);

  onSnapshot(doc(db, "families", FID, "devices", did, "reported", "current"), (s) => {
    const d = s.data() || {};
    const labels = d.appLabels || {};
    const lbl = (p) => ({ pkg: p, label: labels[p] || p });
    state.device = {
      name: d.name || "Thiết bị", gateOn: !!d.gateOn, battery: d.battery,
      updatedAt: d.updatedAt ? d.updatedAt.toMillis() : Date.now(),
      openAllUntil: d.openAllUntil || 0,
    };
    state.allowed = (d.allowed || []).map(lbl);
    state.passes = Object.entries(d.passes || {})
      .filter(([, e]) => e > Date.now()).map(([p, e]) => ({ ...lbl(p), expiry: e }));
    state.allApps = Object.keys(labels).map(lbl);
    paint();
  });

  const reqCol = collection(db, "families", FID, "devices", did, "requests");
  let seen = null; // in-page alert for requests that arrive while the page is open
  onSnapshot(query(reqCol, where("state", "==", "pending")), (s) => {
    state.requests = s.docs.map((x) => {
      const r = x.data();
      return { id: x.id, pkg: r.pkg, label: r.label || r.pkg, minutes: r.minutes,
               createdAt: r.createdAt ? r.createdAt.toMillis() : Date.now() };
    }).sort((a, b) => b.createdAt - a.createdAt);
    if (seen && "Notification" in window && Notification.permission === "granted") {
      state.requests.filter((r) => !seen.has(r.id)).forEach((r) =>
        new Notification("Yêu cầu mở app", { body: r.label + " · " + r.minutes + " phút", icon: "icon-192.png" }));
    }
    seen = new Set(state.requests.map((r) => r.id));
    paint();
  });

  const todayId = new Date().toISOString().slice(0, 10).replace(/-/g, "");
  onSnapshot(doc(db, "families", FID, "devices", did, "usage", todayId), (s) => {
    state.usageToday = toRows(s.data());
    paint();
  });
  getWeek(did).then((rows) => { state.usageWeek = rows; paint(); });

  paint();
  setInterval(paint, 15000);
}

function toRows(data) {
  if (!data || !data.apps) return [];
  const labels = data.labels || {};
  return Object.entries(data.apps).map(([p, sec]) => ({ label: labels[p] || p, sec }))
    .sort((a, b) => b.sec - a.sec).slice(0, 15);
}

async function getWeek(did) {
  const sum = {}, labels = {};
  for (let i = 0; i < 7; i++) {
    const d = new Date(Date.now() - i * 86400000).toISOString().slice(0, 10).replace(/-/g, "");
    const snap = await getDoc(doc(db, "families", FID, "devices", did, "usage", d));
    const data = snap.data();
    if (!data || !data.apps) continue;
    Object.assign(labels, data.labels || {});
    for (const [p, sec] of Object.entries(data.apps)) sum[p] = (sum[p] || 0) + sec;
  }
  return Object.entries(sum).map(([p, sec]) => ({ label: labels[p] || p, sec }))
    .sort((a, b) => b.sec - a.sec).slice(0, 15);
}

function makeApi(did) {
  const desired = doc(db, "families", FID, "devices", did, "desired", "current");
  const bump = async (patch) => {
    const cur = (await getDoc(desired)).data() || {};
    await setDoc(desired, { ...cur, ...patch, rev: (cur.rev || 0) + 1 }, { merge: true });
  };
  return {
    decide: (id, ok) => updateDoc(
      doc(db, "families", FID, "devices", did, "requests", id),
      { state: ok ? "approved" : "denied", decidedBy: auth.currentUser.uid, decidedAt: serverTimestamp() }),
    setAllowed: (pkgs) => bump({ allowed: pkgs }),
    openUpdates: (on) => bump({ openAllUntil: on ? Date.now() + 30 * 60000 : 0 }),
    turnOff: () => bump({ gateOn: false }),
  };
}

function pairingUI(render) {
  const wrap = document.createElement("div");
  wrap.className = "card";
  wrap.innerHTML = '<h2>Ghép thiết bị</h2><div class="pair">' +
    '<input id="code" inputmode="numeric" placeholder="Mã 6 số" ' +
    'style="flex:1;padding:10px;border-radius:10px;border:1px solid var(--line)">' +
    '<button class="ok" id="go">Ghép</button></div>';
  appEl.appendChild(wrap);
  document.getElementById("go").onclick = async () => {
    const code = document.getElementById("code").value.trim();
    const ps = await getDoc(doc(db, "families", FID, "pairing", code));
    if (!ps.exists()) return alert("Mã không đúng hoặc đã hết hạn.");
    const did = "dev-" + code;
    await setDoc(devRef(did), { deviceUid: ps.data().deviceUid, pairedAt: serverTimestamp() });
    location.reload();
  };
}
