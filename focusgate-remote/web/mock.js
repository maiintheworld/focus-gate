// Demo data so the page renders without a real Firebase project (open with ?demo=1).
window.FG_MOCK = {
  device: { name: "Điện thoại của Minh", gateOn: true, battery: 72,
            updatedAt: Date.now() - 42 * 1000, openAllUntil: 0 },
  allowed: [
    { pkg: "com.zing.zalo", label: "Zalo" },
    { pkg: "com.android.dialer", label: "Điện thoại" },
    { pkg: "com.android.messaging", label: "Tin nhắn" },
    { pkg: "com.acb.mobile", label: "ACB Bank" },
  ],
  passes: [ { pkg: "com.google.youtube", label: "YouTube", expiry: Date.now() + 9 * 60000 } ],
  requests: [
    { id: "r1", label: "Liên Quân Mobile", pkg: "com.garena.aov", minutes: 30, createdAt: Date.now() - 3 * 60000 },
    { id: "r2", label: "TikTok", pkg: "com.ss.tiktok", minutes: 15, createdAt: Date.now() - 20 * 1000 },
  ],
  allApps: [
    { pkg: "com.garena.aov", label: "Liên Quân Mobile" },
    { pkg: "com.ss.tiktok", label: "TikTok" },
    { pkg: "com.google.youtube", label: "YouTube" },
    { pkg: "com.facebook.katana", label: "Facebook" },
  ],
  usageToday: [
    { label: "Liên Quân Mobile", sec: 7500 }, { label: "Zalo", sec: 4800 },
    { label: "YouTube", sec: 2700 }, { label: "TikTok", sec: 1500 },
  ],
  usageWeek: [
    { label: "Liên Quân Mobile", sec: 54000 }, { label: "YouTube", sec: 23400 },
    { label: "Zalo", sec: 19800 }, { label: "TikTok", sec: 12600 },
  ],
};
