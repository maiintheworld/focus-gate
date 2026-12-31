import { readFileSync } from "node:fs";
import {
  initializeTestEnvironment, assertSucceeds, assertFails,
} from "@firebase/rules-unit-testing";
import {
  doc, setDoc, updateDoc, getDoc, serverTimestamp,
} from "firebase/firestore";

const env = await initializeTestEnvironment({
  projectId: "fg-test",
  firestore: { rules: readFileSync("firestore.rules", "utf8"), host: "127.0.0.1", port: 8080 },
});

const FID = "fam1";
const p = (ctx) => ctx.firestore();
const path = (db, ...s) => doc(db, ...s);

// Seed with rules disabled.
await env.withSecurityRulesDisabled(async (ctx) => {
  const db = ctx.firestore();
  await setDoc(path(db, "families", FID), { createdBy: "parent1" });
  await setDoc(path(db, "families", FID, "members", "parent1"), { role: "parent" });
  await setDoc(path(db, "families", FID, "devices", "dev1"), { deviceUid: "devuid1" });
  await setDoc(path(db, "families", FID, "devices", "dev1", "requests", "pending1"),
    { state: "pending", pkg: "com.x", label: "X", minutes: 30 });
  await setDoc(path(db, "families", FID, "devices", "dev1", "requests", "approved1"),
    { state: "approved", pkg: "com.y", label: "Y", minutes: 15 });
  await setDoc(path(db, "families", FID, "devices", "dev1", "desired", "current"), { rev: 0 });
});

const parent = p(env.authenticatedContext("parent1"));
const device = p(env.authenticatedContext("devuid1"));
const stranger = p(env.authenticatedContext("stranger"));

let pass = 0, fail = 0;
async function check(name, promise) {
  try { await promise; console.log("  ✓", name); pass++; }
  catch (e) { console.log("  ✗", name, "—", e.message); fail++; }
}
const R = (db, ...s) => doc(db, "families", FID, "devices", "dev1", ...s);

console.log("Self-approval guard (the key one):");
await check("device CANNOT approve its own request",
  assertFails(updateDoc(R(device, "requests", "pending1"),
    { state: "approved", decidedBy: "devuid1", decidedAt: serverTimestamp() })));
await check("parent CAN approve a pending request",
  assertSucceeds(updateDoc(R(parent, "requests", "pending1"),
    { state: "approved", decidedBy: "parent1", decidedAt: serverTimestamp() })));

console.log("Requests:");
await check("device CAN create a pending request",
  assertSucceeds(setDoc(R(device, "requests", "new1"),
    { state: "pending", pkg: "com.z", label: "Z", minutes: 10, createdAt: serverTimestamp() })));
await check("device CANNOT create an already-approved request",
  assertFails(setDoc(R(device, "requests", "cheat"),
    { state: "approved", pkg: "com.z", label: "Z", minutes: 10, createdAt: serverTimestamp() })));
await check("device CAN mark an approved request applied",
  assertSucceeds(updateDoc(R(device, "requests", "approved1"), { appliedAt: serverTimestamp() })));
await check("device CANNOT flip an approved request back via appliedAt trick",
  assertFails(updateDoc(R(device, "requests", "approved1"), { state: "denied" })));

console.log("Desired (commands) vs reported (status):");
await check("device CANNOT write desired (commands)",
  assertFails(setDoc(R(device, "desired", "current"), { gateOn: false, rev: 1 })));
await check("parent CAN write desired",
  assertSucceeds(setDoc(R(parent, "desired", "current"), { allowed: ["com.x"], rev: 1 })));
await check("device CAN write its reported status",
  assertSucceeds(setDoc(R(device, "reported", "current"), { gateOn: true })));
await check("device CAN read desired (to obey)",
  assertSucceeds(getDoc(R(device, "desired", "current"))));

console.log("Outsiders:");
await check("stranger CANNOT read the device",
  assertFails(getDoc(doc(stranger, "families", FID, "devices", "dev1"))));
await check("stranger CANNOT write desired",
  assertFails(setDoc(R(stranger, "desired", "current"), { rev: 9 })));

await env.cleanup();
console.log(`\nRESULT: ${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
