// Copy to firebase-config.js and paste your Firebase project's web config.
// Get it at: Firebase console > Project settings > Your apps > Web app.
window.FIREBASE_CONFIG = {
  apiKey: "...",
  authDomain: "YOUR-PROJECT.firebaseapp.com",
  projectId: "YOUR-PROJECT",
  storageBucket: "YOUR-PROJECT.appspot.com",
  messagingSenderId: "...",
  appId: "...",
};
// The family id this dashboard manages (create it once from the dashboard).
window.FG_FAMILY_ID = "family-1";
// For push notifications: Firebase console > Project settings > Cloud Messaging
// > Web Push certificates > Key pair.
window.FG_VAPID_KEY = "YOUR_WEB_PUSH_VAPID_KEY";
