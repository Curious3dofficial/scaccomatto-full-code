/**
 * Scaccomatto email codes.
 *
 * A tiny free web service (Google Apps Script) that emails a 6-digit code to a player
 * who's making an account, checks the code they type in, and then marks their Firebase
 * account's email as confirmed. Setup: see SETUP.md next to this file.
 *
 * Script properties it needs (Project Settings > Script properties):
 *   FIREBASE_API_KEY   the apiKey from firebase.properties (it's public anyway)
 *   SERVICE_ACCOUNT    the whole JSON file from Firebase > Project settings > Service
 *                      accounts > Generate new private key. Secret: never put it anywhere else.
 *
 * The game sends POST {"action": "send"|"verify", "idToken": "...", "code": "123456"}
 * and gets back {"ok": true} or {"ok": false, "error": "a sentence for the player"}.
 *
 * Deleting an account is confirmed by email too:
 *   "deleteSend"    emails a 6-digit code that confirms deleting the account
 *   "deleteVerify"  checks that code ({"ok": true} when it's right)
 *   "deleteCheck"   {"ok": true, "confirmed": true} once the player has clicked the link
 *                   (the fallback when today's emails are used up: Firebase sends a link,
 *                   and clicking it opens this web app -- doGet below -- which checks it)
 *
 * Signing in with a username (no idToken -- that's what it's for):
 *   {"action": "usernameSignIn", "username": "...", "password": "..."}
 *   Finds the account's email here, out of sight, and signs in with Firebase, so Firebase's
 *   own limits on wrong passwords apply (plus a few of ours below). Answers Firebase's
 *   sign-in ({"ok": true, "idToken", "refreshToken", "localId", "expiresIn", "email"}) or
 *   {"ok": false, "status": 401|429|503, "error": "..."}. Passwords are never logged or kept.
 */

const CODE_MINUTES = 10;          // a code works this long
const RESEND_SECONDS = 45;        // at least this long between two emails to one player
const MAX_TRIES = 5;              // wrong guesses before the code is thrown away
const MAX_SENDS_PER_DAY = 10;     // emails per player per day (Gmail allows ~100 a day in all)
const SIGNIN_TRIES = 8;           // wrong passwords for one username per 15 minutes
const SIGNIN_TRIES_ALL = 400;     // username sign-ins per 15 minutes, everyone together

function doPost(e) {
  let out;
  try {
    const req = JSON.parse((e && e.postData && e.postData.contents) || '{}');
    if (req.action === 'usernameSignIn') {
      out = usernameSignIn_(req.username, req.password);
    } else {
    const user = lookup_(req.idToken);
    if (req.action === 'send') out = send_(user);
    else if (req.action === 'verify') out = verify_(user, String(req.code || ''));
    else if (req.action === 'deleteSend') out = deleteSend_(user);
    else if (req.action === 'deleteVerify') out = deleteVerify_(user, String(req.code || ''));
    else if (req.action === 'deleteCheck') out = deleteCheck_(user);
    else out = { ok: false, error: 'Unknown request.' };
    }
  } catch (err) {
    out = { ok: false, error: (err && err.message) || 'Something went wrong. Try again.' };
  }
  // shows up when you click a run in Executions (no emails or codes are written here)
  console.log((e && e.postData ? 'request' : 'no request') + ' -> ' + (out.ok ? 'ok' : 'error: ' + out.error));
  return ContentService.createTextOutput(JSON.stringify(out)).setMimeType(ContentService.MimeType.JSON);
}

/** Run this once from the editor after setting the properties: it asks for permission and checks the setup. */
function setupCheck() {
  const p = PropertiesService.getScriptProperties();
  if (!p.getProperty('FIREBASE_API_KEY')) throw new Error('FIREBASE_API_KEY is missing.');
  const sa = JSON.parse(p.getProperty('SERVICE_ACCOUNT') || '{}');
  if (!sa.client_email || !sa.private_key || !sa.project_id) throw new Error('SERVICE_ACCOUNT is missing or not the whole JSON file.');
  accessToken_();
  Logger.log('All good. Emails left today: ' + MailApp.getRemainingDailyQuota());
}

// ── who is asking ─────────────────────────────────────────────────────────────

function lookup_(idToken) {
  if (!idToken) throw new Error('Sign in again.');
  const key = PropertiesService.getScriptProperties().getProperty('FIREBASE_API_KEY');
  const r = UrlFetchApp.fetch('https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=' + key, {
    method: 'post', contentType: 'application/json',
    payload: JSON.stringify({ idToken: idToken }), muteHttpExceptions: true
  });
  if (r.getResponseCode() !== 200) throw new Error('Sign in again.');
  const users = JSON.parse(r.getContentText()).users || [];
  if (!users.length || !users[0].email) throw new Error('Sign in again.');
  return { uid: users[0].localId, email: users[0].email, verified: !!users[0].emailVerified };
}

// ── signing in with a username ───────────────────────────────────────────────

function usernameSignIn_(name, password) {
  const WRONG = { ok: false, status: 401, error: 'Wrong username or password.' };
  const u = String(name || '').trim().replace(/^@/, '').toLowerCase();
  password = String(password || '');
  if (!/^[a-z][a-z0-9_-]{3,11}$/.test(u) || !password) return WRONG;
  const cache = CacheService.getScriptCache();
  const slot = Math.floor(Date.now() / (15 * 60 * 1000));
  const userKey = 'utry:' + u + ':' + slot, allKey = 'utry-all:' + slot;
  const lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    const tries = Number(cache.get(userKey) || 0), all = Number(cache.get(allKey) || 0);
    if (tries >= SIGNIN_TRIES || all >= SIGNIN_TRIES_ALL) {
      return { ok: false, status: 429, error: 'Too many sign-in tries. Wait a few minutes, or sign in with your email.' };
    }
    cache.put(allKey, String(all + 1), 20 * 60);
  } finally {
    lock.releaseLock();
  }
  let email = null;
  try {
    const uid = db_('usernames/' + u, 'get');
    if (typeof uid === 'string') email = emailOf_(uid);
  } catch (err) {
    if (!/doesn't exist/.test(String(err && err.message))) {
      return { ok: false, status: 503, error: 'Couldn\'t sign in right now. Try again in a minute.' };
    }
  }
  if (!email) { countWrong_(userKey); return WRONG; }
  const key = PropertiesService.getScriptProperties().getProperty('FIREBASE_API_KEY');
  const r = UrlFetchApp.fetch('https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=' + key, {
    method: 'post', contentType: 'application/json', muteHttpExceptions: true,
    payload: JSON.stringify({ email: email, password: password, returnSecureToken: true })
  });
  if (r.getResponseCode() === 200) {
    const a = JSON.parse(r.getContentText());
    return { ok: true, idToken: a.idToken, refreshToken: a.refreshToken, localId: a.localId,
             expiresIn: a.expiresIn, email: email };
  }
  let why = '';
  try { why = String((JSON.parse(r.getContentText()).error || {}).message || ''); } catch (ignored) { }
  if (/TOO_MANY_ATTEMPTS/.test(why)) {
    return { ok: false, status: 429, error: 'Too many sign-in tries. Wait a few minutes, or sign in with your email.' };
  }
  if (/USER_DISABLED/.test(why)) return { ok: false, status: 403, error: 'This account has been turned off.' };
  countWrong_(userKey);
  return WRONG;
}

function countWrong_(key) {
  const cache = CacheService.getScriptCache();
  const lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try { cache.put(key, String(Number(cache.get(key) || 0) + 1), 20 * 60); } finally { lock.releaseLock(); }
}

/**
 * Run once from the editor after this version is deployed: removes every old username
 * sign-in box (loginKeys) from the database. They aren't used any more.
 */
function removeLoginKeys() {
  db_('loginKeys', 'delete');
  Logger.log('Done: the old username sign-in boxes are gone.');
}

// ── sending a code ────────────────────────────────────────────────────────────

function send_(user) {
  if (user.verified) { console.log('already confirmed, no email sent'); return { ok: true }; }
  const cache = CacheService.getScriptCache();
  const lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    if (cache.get('wait:' + user.uid)) return { ok: false, error: 'Wait a moment before asking for another code.' };
    const dayKey = 'sent:' + user.uid + ':' + Utilities.formatDate(new Date(), 'UTC', 'yyyyMMdd');
    const sent = Number(cache.get(dayKey) || 0);
    if (sent >= MAX_SENDS_PER_DAY) return { ok: false, error: 'That\'s a lot of codes for one day. Try again tomorrow.' };
    if (MailApp.getRemainingDailyQuota() < 1) return { ok: false, error: 'We can\'t send more emails today. Try again tomorrow.' };

    const code = newCode_();
    const expires = Date.now() + CODE_MINUTES * 60 * 1000;
    cache.put('code:' + user.uid, JSON.stringify({ h: hash_(user.uid + ':' + code), tries: 0, exp: expires }), CODE_MINUTES * 60);
    cache.put('wait:' + user.uid, '1', RESEND_SECONDS);
    cache.put(dayKey, String(sent + 1), 6 * 60 * 60);

    // Kept plain on purpose: a short, personal-looking text email (no code in the subject,
    // no styling, no links) is much less likely to be put in spam.
    try {
      MailApp.sendEmail({
      to: user.email,
      name: 'Scaccomatto',
      subject: 'Your Scaccomatto confirmation code',
      body: 'Hi,\n\n'
          + 'Thanks for making a Scaccomatto account. Your confirmation code is:\n\n'
          + '    ' + code + '\n\n'
          + 'It works for ' + CODE_MINUTES + ' minutes.\n\n'
          + 'If you didn\'t make an account, you can ignore this email.\n\n'
          + 'Alekhine Studios'
      });
    } catch (mailErr) {
      // Gmail's own daily limit: forget this code and tell the game, so it sends the link instead
      cache.remove('code:' + user.uid);
      cache.remove('wait:' + user.uid);
      cache.put(dayKey, String(sent), 6 * 60 * 60);
      if (/too many times|quota|limit/i.test(String(mailErr && mailErr.message))) {
        return { ok: false, error: 'We can\'t send more emails today. Try again tomorrow.' };
      }
      throw mailErr;
    }
    console.log('code emailed');
    return { ok: true };
  } finally {
    lock.releaseLock();
  }
}

/** Six random digits (from a random UUID, so not guessable from the time). */
function newCode_() {
  const hex = Utilities.getUuid().replace(/-/g, '');
  let n = 0;
  for (let i = 0; i < 12; i++) n = (n * 16 + parseInt(hex[i], 16)) % 1000000;
  return ('000000' + n).slice(-6);
}

function hash_(s) {
  return Utilities.base64Encode(Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, s, Utilities.Charset.UTF_8));
}

// ── checking a code ───────────────────────────────────────────────────────────

function verify_(user, code) {
  if (user.verified) return { ok: true };
  if (!/^\d{6}$/.test(code)) return { ok: false, error: 'Enter the 6 digits from the email.' };
  const cache = CacheService.getScriptCache();
  const lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    const raw = cache.get('code:' + user.uid);
    if (!raw) return { ok: false, error: 'That code has run out. Ask for a new one.' };
    const saved = JSON.parse(raw);
    const left = Math.floor((saved.exp - Date.now()) / 1000);
    if (left <= 0) {
      cache.remove('code:' + user.uid);
      return { ok: false, error: 'That code has run out. Ask for a new one.' };
    }
    if (saved.h !== hash_(user.uid + ':' + code)) {
      saved.tries++;
      if (saved.tries >= MAX_TRIES) {
        cache.remove('code:' + user.uid);
        return { ok: false, error: 'Too many wrong tries. Ask for a new code.' };
      }
      cache.put('code:' + user.uid, JSON.stringify(saved), Math.max(1, left));
      return { ok: false, error: 'That code isn\'t right. Check the email and try again.' };
    }
    markVerified_(user.uid);
    cache.remove('code:' + user.uid);
    return { ok: true };
  } finally {
    lock.releaseLock();
  }
}

// ── confirming an account deletion ───────────────────────────────────────────

/** Emails the code that confirms deleting the account (same limits as the sign-up codes). */
function deleteSend_(user) {
  const cache = CacheService.getScriptCache();
  const lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    if (cache.get('dwait:' + user.uid)) return { ok: false, error: 'Wait a moment before asking for another code.' };
    const dayKey = 'dsent:' + user.uid + ':' + Utilities.formatDate(new Date(), 'UTC', 'yyyyMMdd');
    const sent = Number(cache.get(dayKey) || 0);
    if (sent >= MAX_SENDS_PER_DAY) return { ok: false, error: 'That\'s a lot of codes for one day. Try again tomorrow.' };
    if (MailApp.getRemainingDailyQuota() < 1) return { ok: false, error: 'We can\'t send more emails today. Try again tomorrow.' };

    const code = newCode_();
    const expires = Date.now() + CODE_MINUTES * 60 * 1000;
    cache.put('dcode:' + user.uid, JSON.stringify({ h: hash_('delete:' + user.uid + ':' + code), tries: 0, exp: expires }), CODE_MINUTES * 60);
    cache.put('dwait:' + user.uid, '1', RESEND_SECONDS);
    cache.put(dayKey, String(sent + 1), 6 * 60 * 60);
    try {
      MailApp.sendEmail({
        to: user.email,
        name: 'Scaccomatto',
        subject: 'Confirm deleting your Scaccomatto account',
        body: 'Hi,\n\n'
            + 'Someone (hopefully you) asked to delete the Scaccomatto account for this email.\n'
            + 'To delete it, type this code in the game:\n\n'
            + '    ' + code + '\n\n'
            + 'It works for ' + CODE_MINUTES + ' minutes. Deleting can\'t be undone.\n\n'
            + 'If this wasn\'t you, don\'t share the code with anyone and change your password.\n\n'
            + 'Alekhine Studios'
      });
    } catch (mailErr) {
      cache.remove('dcode:' + user.uid);
      cache.remove('dwait:' + user.uid);
      cache.put(dayKey, String(sent), 6 * 60 * 60);
      if (/too many times|quota|limit/i.test(String(mailErr && mailErr.message))) {
        return { ok: false, error: 'We can\'t send more emails today. Try again tomorrow.' };
      }
      throw mailErr;
    }
    console.log('delete code emailed');
    return { ok: true };
  } finally {
    lock.releaseLock();
  }
}

/** Checks the delete code: {"ok": true} when it's right (the game then deletes the account). */
function deleteVerify_(user, code) {
  if (!/^\d{6}$/.test(code)) return { ok: false, error: 'Enter the 6 digits from the email.' };
  const cache = CacheService.getScriptCache();
  const lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    const raw = cache.get('dcode:' + user.uid);
    if (!raw) return { ok: false, error: 'That code has run out. Ask for a new one.' };
    const saved = JSON.parse(raw);
    const left = Math.floor((saved.exp - Date.now()) / 1000);
    if (left <= 0) {
      cache.remove('dcode:' + user.uid);
      return { ok: false, error: 'That code has run out. Ask for a new one.' };
    }
    if (saved.h !== hash_('delete:' + user.uid + ':' + code)) {
      saved.tries++;
      if (saved.tries >= MAX_TRIES) {
        cache.remove('dcode:' + user.uid);
        return { ok: false, error: 'Too many wrong tries. Ask for a new code.' };
      }
      cache.put('dcode:' + user.uid, JSON.stringify(saved), Math.max(1, left));
      return { ok: false, error: 'That code isn\'t right. Check the email and try again.' };
    }
    cache.remove('dcode:' + user.uid);
    return { ok: true };
  } finally {
    lock.releaseLock();
  }
}

/** Has the player clicked the delete link yet? */
function deleteCheck_(user) {
  const done = CacheService.getScriptCache().get('delok:' + user.uid);
  return { ok: true, confirmed: !!done };
}

/**
 * The delete link from the email lands here (Firebase sends it when today's emails are used
 * up). It checks the link really is for that account, notes that it was clicked (the game is
 * waiting for that), and shows a short page.
 */
function doGet(e) {
  const p = (e && e.parameter) || {};
  let title, text;
  try {
    if (!p.del || !p.oobCode) throw new Error('This link is incomplete. Ask for a new one in the game.');
    const email = emailOf_(p.del);
    const key = PropertiesService.getScriptProperties().getProperty('FIREBASE_API_KEY');
    const r = UrlFetchApp.fetch('https://identitytoolkit.googleapis.com/v1/accounts:signInWithEmailLink?key=' + key, {
      method: 'post', contentType: 'application/json',
      payload: JSON.stringify({ email: email, oobCode: p.oobCode }), muteHttpExceptions: true
    });
    if (r.getResponseCode() !== 200) throw new Error('This link has run out or was already used. Ask for a new one in the game.');
    if (JSON.parse(r.getContentText()).localId !== p.del) throw new Error('This link isn\'t for this account.');
    CacheService.getScriptCache().put('delok:' + p.del, '1', 30 * 60);
    title = 'Confirmed';
    text = 'Go back to Scaccomatto: your account is being deleted now. You can close this page.';
    console.log('delete link confirmed');
  } catch (err) {
    title = 'That didn\'t work';
    text = (err && err.message) || 'Something went wrong. Ask for a new link in the game.';
  }
  const html = '<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">'
      + '<title>Scaccomatto</title><body style="margin:0;background:#232228;color:#fff;font-family:system-ui,sans-serif;'
      + 'display:flex;align-items:center;justify-content:center;min-height:100vh">'
      + '<div style="max-width:420px;padding:32px;text-align:center"><h1 style="margin:0 0 12px">' + title + '</h1>'
      + '<p style="color:#9c9aa6;font-size:17px;line-height:1.5">' + text + '</p></div></body>';
  return HtmlService.createHtmlOutput(html).setTitle('Scaccomatto');
}

/** The email of account {@code uid} (asked with the service account). */
function emailOf_(uid) {
  const sa = JSON.parse(PropertiesService.getScriptProperties().getProperty('SERVICE_ACCOUNT'));
  const r = UrlFetchApp.fetch('https://identitytoolkit.googleapis.com/v1/projects/' + sa.project_id + '/accounts:lookup', {
    method: 'post', contentType: 'application/json',
    headers: { Authorization: 'Bearer ' + accessToken_() },
    payload: JSON.stringify({ localId: [uid] }), muteHttpExceptions: true
  });
  const users = r.getResponseCode() === 200 ? (JSON.parse(r.getContentText()).users || []) : [];
  if (!users.length || !users[0].email) throw new Error('That account doesn\'t exist any more.');
  return users[0].email;
}

// ── telling Firebase the email is confirmed ──────────────────────────────────

function markVerified_(uid) {
  const sa = JSON.parse(PropertiesService.getScriptProperties().getProperty('SERVICE_ACCOUNT'));
  const r = UrlFetchApp.fetch('https://identitytoolkit.googleapis.com/v1/projects/' + sa.project_id + '/accounts:update', {
    method: 'post', contentType: 'application/json',
    headers: { Authorization: 'Bearer ' + accessToken_() },
    payload: JSON.stringify({ localId: uid, emailVerified: true }), muteHttpExceptions: true
  });
  if (r.getResponseCode() !== 200) throw new Error('We couldn\'t confirm your email right now. Try again in a minute.');
}

/** A short-lived sign-in for the service account (signed here, never leaves Google). */
function accessToken_() {
  const cache = CacheService.getScriptCache();
  const kept = cache.get('sa-token-2');
  if (kept) return kept;
  const sa = JSON.parse(PropertiesService.getScriptProperties().getProperty('SERVICE_ACCOUNT'));
  const now = Math.floor(Date.now() / 1000);
  const b64 = function (x) { return Utilities.base64EncodeWebSafe(x).replace(/=+$/, ''); };
  const head = b64(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claims = b64(JSON.stringify({
    iss: sa.client_email,
    scope: 'https://www.googleapis.com/auth/identitytoolkit https://www.googleapis.com/auth/cloud-platform '
        + 'https://www.googleapis.com/auth/firebase.database https://www.googleapis.com/auth/userinfo.email',
    aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 3600
  }));
  const sig = b64(Utilities.computeRsaSha256Signature(head + '.' + claims, sa.private_key));
  const r = UrlFetchApp.fetch('https://oauth2.googleapis.com/token', {
    method: 'post', muteHttpExceptions: true,
    payload: { grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: head + '.' + claims + '.' + sig }
  });
  if (r.getResponseCode() !== 200) throw new Error('We couldn\'t confirm your email right now. Try again in a minute.');
  const token = JSON.parse(r.getContentText()).access_token;
  cache.put('sa-token-2', token, 50 * 60);
  return token;
}


// ── tidying up deleted accounts ──────────────────────────────────────────────
//
// Deleting a user under Firebase > Authentication only removes their sign-in: their player,
// username, picture, friends and so on stay in the database (and show up in the game's
// leaderboard and Moderation list). Run these from the editor (pick the function at the
// top, then Run):
//   listDeletedAccounts()    -- only lists who's left over (changes nothing)
//   cleanupDeletedAccounts() -- removes everything those players left behind

const DATABASE_URL = 'https://scaccomatto-multiplayer-default-rtdb.asia-southeast1.firebasedatabase.app';

function listDeletedAccounts() { tidy_(false); }
function cleanupDeletedAccounts() { tidy_(true); }

function db_(path, method, body) {
  const url = (PropertiesService.getScriptProperties().getProperty('DATABASE_URL') || DATABASE_URL)
      + '/' + path + '.json' + (method === 'get' && path === 'players' ? '?shallow=true' : '');
  const r = UrlFetchApp.fetch(url, {
    method: method, contentType: 'application/json', muteHttpExceptions: true,
    headers: { Authorization: 'Bearer ' + accessToken_() },
    payload: body === undefined ? undefined : JSON.stringify(body)
  });
  if (r.getResponseCode() !== 200) throw new Error('Database ' + method + ' ' + path + ': ' + r.getResponseCode() + ' ' + r.getContentText());
  return JSON.parse(r.getContentText() || 'null');
}

/** The account ids (of these) that still exist in Authentication. */
function existing_(uids) {
  const sa = JSON.parse(PropertiesService.getScriptProperties().getProperty('SERVICE_ACCOUNT'));
  const alive = {};
  for (let i = 0; i < uids.length; i += 100) {
    const r = UrlFetchApp.fetch('https://identitytoolkit.googleapis.com/v1/projects/' + sa.project_id + '/accounts:lookup', {
      method: 'post', contentType: 'application/json', muteHttpExceptions: true,
      headers: { Authorization: 'Bearer ' + accessToken_() },
      payload: JSON.stringify({ localId: uids.slice(i, i + 100) })
    });
    if (r.getResponseCode() !== 200) throw new Error('Auth lookup: ' + r.getResponseCode() + ' ' + r.getContentText());
    (JSON.parse(r.getContentText()).users || []).forEach(function (u) { alive[u.localId] = true; });
  }
  return alive;
}

function tidy_(really) {
  const players = db_('players', 'get') || {};
  const uids = Object.keys(players);
  const alive = existing_(uids);
  const gone = uids.filter(function (u) { return !alive[u]; });
  if (!gone.length) { Logger.log('Nothing to tidy: every player in the database still has an account.'); return; }
  const friends = db_('friends', 'get') || {};
  const requests = db_('friendRequests', 'get') || {};
  const challenges = db_('challenges', 'get') || {};
  const schedules = db_('schedules', 'get') || {};
  const update = {};
  gone.forEach(function (uid) {
    const p = db_('players/' + uid, 'get') || {};
    const name = String(p.username || '').toLowerCase();
    Logger.log((really ? 'Removing ' : 'Left over: ') + (p.name || '?') + ' (@' + (p.username || '?') + ', ' + uid + ')');
    ['players', 'avatars', 'saves', 'claims', 'friends', 'friendRequests', 'online', 'presence', 'challenges',
     'restrictions', 'sanctions', 'nameFlags', 'schedules', 'reports', 'banned'].forEach(function (n) {
      update[n + '/' + uid] = null;
    });
    if (name) { update['usernames/' + name] = null; update['loginKeys/' + name] = null; }
    // their place in other players' lists
    Object.keys(friends).forEach(function (o) { if (friends[o] && friends[o][uid] !== undefined) update['friends/' + o + '/' + uid] = null; });
    Object.keys(requests).forEach(function (o) { if (requests[o] && requests[o][uid] !== undefined) update['friendRequests/' + o + '/' + uid] = null; });
    Object.keys(challenges).forEach(function (o) { if (challenges[o] && challenges[o][uid] !== undefined) update['challenges/' + o + '/' + uid] = null; });
    Object.keys(schedules).forEach(function (o) { if (schedules[o] && schedules[o][uid] !== undefined) update['schedules/' + o + '/' + uid] = null; });
  });
  if (!really) { Logger.log(gone.length + ' left over. Run cleanupDeletedAccounts to remove them.'); return; }
  db_('', 'patch', update);
  Logger.log('Done: removed ' + gone.length + ' deleted account(s) from the database.');
}
