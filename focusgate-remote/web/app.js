// Parent dashboard. Works in two modes:
//   ?demo=1  -> renders with mock data, no network (for previewing the UI)
//   live     -> needs firebase-config.js; uses Firebase Auth + Firestore
const qs = new URLSearchParams(location.search);
const DEMO = qs.get("demo") === "1" || !window.FIREBASE_CONFIG;
const app = document.getElementById("app");
const subEl = document.getElementById("sub");

const fmtAgo = (t) => {
  const s = Math.max(0, Math.round((Date.now() - t) / 1000));
  if (s < 60) return s + " giây trước";
  if (s < 3600) return Math.round(s / 60) + " phút trước";
  return Math.round(s / 3600) + " giờ trước";
};
const fmtLeft = (t) => {
  const m = Math.max(0, Math.round((t - Date.now()) / 60000));
  return m >= 60 ? Math.floor(m / 60) + "g " + (m % 60) + "p" : m + " phút";
};
const fmtDur = (sec) => {
  const m = Math.round(sec / 60);
  return m >= 60 ? Math.floor(m / 60) + " giờ " + (m % 60) + " phút" : m + " phút";
};
const el = (tag, cls, txt) => {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (txt != null) e.textContent = txt;
  return e;
};

function render(state, api) {
  app.innerHTML = "";
  subEl.textContent = state.device.name || "Thiết bị";

  // --- status ---
  const st = el("section", "card");
  st.appendChild(el("h2", null, "Trạng thái"));
  const r1 = el("div", "row");
  r1.appendChild(el("span", "name", state.device.name));
  const b = el("span", "badge" + (state.device.gateOn ? " on" : ""),
    state.device.gateOn ? "Cổng đang bật" : "Cổng tắt");
  r1.appendChild(b);
  st.appendChild(r1);
  const r2 = el("div", "row");
  r2.appendChild(el("span", "muted", "Cập nhật"));
  const stale = Date.now() - state.device.updatedAt > 3 * 3600 * 1000; // > 3 giờ không báo
  const ago = el("span", "muted", fmtAgo(state.device.updatedAt));
  if (stale) { ago.style.color = "var(--warn)"; ago.style.fontWeight = "700"; }
  r2.appendChild(ago);
  st.appendChild(r2);
  if (stale) {
    const w = el("div", null,
      "⚠️ Máy con không gửi tín hiệu hơn " +
      fmtAgo(state.device.updatedAt).replace(" trước", "") +
      ". Máy con lẽ ra tự báo mỗi giờ — nếu im lặng lâu, có thể đang tắt, mất mạng, hết pin, " +
      "hoặc đã bị xóa/khôi phục cài đặt gốc.");
    w.style.cssText =
      "margin-top:10px;padding:10px 12px;border-radius:10px;" +
      "background:rgba(178,59,59,.12);color:var(--warn);font-size:14px;font-weight:600";
    st.appendChild(w);
  }
  if (state.device.battery != null) {
    const r3 = el("div", "row");
    r3.appendChild(el("span", "muted", "Pin"));
    r3.appendChild(el("span", "muted", state.device.battery + "%"));
    st.appendChild(r3);
  }
  if (state.device.openAllUntil > Date.now()) {
    const r4 = el("div", "row");
    r4.appendChild(el("span", "muted", "Đang mở mọi app để cập nhật"));
    r4.appendChild(el("span", "badge on", "còn " + fmtLeft(state.device.openAllUntil)));
    st.appendChild(r4);
  }
  app.appendChild(st);

  // --- pending requests ---
  const rq = el("section", "card");
  rq.appendChild(el("h2", null, "Yêu cầu mở app (" + state.requests.length + ")"));
  if (!state.requests.length) rq.appendChild(el("div", "empty", "Không có yêu cầu nào."));
  state.requests.forEach((req) => {
    const c = el("div", "req");
    const top = el("div", "row");
    top.appendChild(el("span", "name", req.label));
    top.appendChild(el("span", "muted", req.minutes + " phút · " + fmtAgo(req.createdAt)));
    c.appendChild(top);
    const pair = el("div", "pair");
    const ok = el("button", "ok", "Duyệt");
    ok.onclick = () => api.decide(req.id, true);
    const no = el("button", "no", "Từ chối");
    no.onclick = () => api.decide(req.id, false);
    pair.appendChild(ok); pair.appendChild(no);
    c.appendChild(pair);
    rq.appendChild(c);
  });
  app.appendChild(rq);

  // --- active temporary passes ---
  if (state.passes.length) {
    const ps = el("section", "card");
    ps.appendChild(el("h2", null, "Đang tạm mở"));
    state.passes.forEach((p) => {
      const r = el("div", "row");
      r.appendChild(el("span", "name", p.label));
      r.appendChild(el("span", "badge on", "còn " + fmtLeft(p.expiry)));
      ps.appendChild(r);
    });
    app.appendChild(ps);
  }

  // --- remote controls ---
  const ctl = el("section", "card");
  ctl.appendChild(el("h2", null, "Điều khiển"));
  const upd = el("button", "btn sec",
    state.device.openAllUntil > Date.now() ? "Kết thúc cập nhật ngay" : "Mở cả máy 30 phút để cập nhật");
  upd.onclick = () => api.openUpdates(!(state.device.openAllUntil > Date.now()));
  ctl.appendChild(upd);
  const off = el("button", "btn warn", "Tắt cổng (mở lại mọi app)");
  off.onclick = () => { if (confirm("Tắt cổng và mở lại mọi app?")) api.turnOff(); };
  ctl.appendChild(off);
  app.appendChild(ctl);

  // --- always-allowed list ---
  const man = el("section", "card");
  man.appendChild(el("h2", null, "Ứng dụng luôn được mở"));
  const allowedPkgs = new Set(state.allowed.map((a) => a.pkg));
  const union = [...state.allowed, ...state.allApps.filter((a) => !allowedPkgs.has(a.pkg))];
  const picks = {};
  union.forEach((a) => {
    const t = el("label", "toggle");
    const cb = el("input"); cb.type = "checkbox"; cb.checked = allowedPkgs.has(a.pkg);
    picks[a.pkg] = cb;
    t.appendChild(cb); t.appendChild(el("span", null, a.label));
    man.appendChild(t);
  });
  const save = el("button", "btn", "Lưu danh sách");
  save.onclick = () => api.setAllowed(
    union.filter((a) => picks[a.pkg].checked).map((a) => a.pkg));
  man.appendChild(save);
  app.appendChild(man);

  // --- usage ---
  app.appendChild(usageCard("Thời gian dùng hôm nay", state.usageToday));
  app.appendChild(usageCard("7 ngày qua", state.usageWeek));
}

function usageCard(title, rows) {
  const c = el("section", "card");
  c.appendChild(el("h2", null, title));
  if (!rows || !rows.length) { c.appendChild(el("div", "empty", "Chưa có dữ liệu.")); return c; }
  const max = Math.max(...rows.map((r) => r.sec));
  rows.forEach((r) => {
    const row = el("div", "row");
    row.appendChild(el("span", "name", r.label));
    const wrap = el("div", "barwrap");
    const bar = el("div", "bar");
    bar.style.width = Math.round((r.sec / max) * 100) + "%";
    wrap.appendChild(bar);
    row.appendChild(wrap);
    row.appendChild(el("span", "muted", fmtDur(r.sec)));
    c.appendChild(row);
  });
  return c;
}

// ---------- demo backend ----------
function demoApi() {
  const s = window.FG_MOCK;
  const state = {
    device: s.device, allowed: s.allowed, passes: s.passes,
    requests: s.requests, allApps: s.allApps,
    usageToday: s.usageToday, usageWeek: s.usageWeek,
  };
  const api = {
    decide(id, ok) {
      const i = state.requests.findIndex((r) => r.id === id);
      if (i < 0) return;
      const r = state.requests.splice(i, 1)[0];
      if (ok) state.passes.push({ pkg: r.pkg, label: r.label, expiry: Date.now() + r.minutes * 60000 });
      render(state, api);
    },
    setAllowed(pkgs) {
      const by = Object.fromEntries([...state.allowed, ...state.allApps].map((a) => [a.pkg, a]));
      state.allowed = pkgs.map((p) => by[p]).filter(Boolean);
      render(state, api);
    },
    openUpdates(on) { state.device.openAllUntil = on ? Date.now() + 30 * 60000 : 0; render(state, api); },
    turnOff() { state.device.gateOn = false; render(state, api); },
  };
  render(state, api);
  setInterval(() => render(state, api), 15000); // refresh countdowns
}

if (DEMO) {
  demoApi();
} else {
  import("./live.js").then((m) => m.start(render)).catch((e) => {
    app.innerHTML = "";
    app.appendChild(el("p", "empty", "Lỗi tải Firebase: " + e.message));
  });
}
