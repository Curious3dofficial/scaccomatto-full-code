# Scaccomatto Admin Panel: full plan

Planned for **1.4**, released together with Spell Chess (not built yet). The MODERATION button already exists; this replaces
today's single Moderation popup with a full admin panel.

## The shell (same in every section)

- **Opened from:** the MODERATION button. It's full screen, like Settings, in the cream style.
- **Left sidebar:** the Scaccomatto mark, then nav buttons (icon + name) in groups:
  - **Watch:** Overview · Live
  - **People:** Players · Reports · Appeals · Reviews
  - **Act:** Punishments · Messages
  - **Game:** Controls · Announcements · Leaderboard
  - **Team:** Admins · Activity log
  - **System:** Rules · Tools · Panel settings
- **Badges on the nav buttons:** a small red count on any section with work waiting, like *Reports 4* or *Appeals 1*.
- **Top bar:** a global search (loose, so typos still work) that finds players by username or name, and reports by player.
  On the right: your name, your role, and **Back to game**.
- **Sections not built yet** still have their button, with a "Coming in 1.x" page, so the layout never changes as updates arrive.
- **Shortcuts:** `Ctrl+K` jumps to search, `Esc` goes back, and `1–9` switch sections.
- **New reports:** a small toast in the corner, even when the panel is closed (admins only).

---

## WATCH

### 1. Overview (home)
- **Tiles:** total players · online now · in a game now · new today / this week · open reports · open appeals ·
  active mutes · active bans · names to review.
- **Charts (last 30 days):** new players per day, rated games per day, reports per day.
- **Needs attention:** the 5 most urgent items. A player reported by 3 or more people goes to the top,
  then serious reasons (threats, hate) first.
- **Recent activity:** the last 15 punishments, undos and admin actions, with who did them.
- **Health:**
  - code emails left today (out of 100);
  - players connected right now, against the free plan's limit of 100;
  - the latest version and how many players are on older ones.

### 2. Live
- **Games being played now:** both players, mode, clock, how long it has run, and whether it's rated.
- **Waiting:** Quick Match lobbies that are open now.
- **Online:** everyone online, and whether they're in a game.
- *Later:* **Spectate** any live game, and **end a game** (rule-breaking or a stuck game).

---

## PEOPLE

### 3. Players
- **Table columns:** picture, name, @username, rating, games, win %, joined, last seen, country,
  status (online, muted, banned, flagged).
- **Sort** by any column.
- **Filters:** Online · In game · Muted · Banned · Flagged name · New (7 days) · Never played · Big rating jump · Reported.
- **Select several players**, then mute, send a message, or export.
- Click a row to open their **profile**.

### 4. Player profile
- **Header:** picture, name, @username, rating, title badge, record, joined, last seen, country, game version,
  online status. Current punishments are shown as chips.
- **Tabs:**
  - **Overview:**
    - stats and win rate;
    - **rating graph** over time;
    - most-played modes;
    - favourite opponents.
  - **Punish:** today's offense picker and step preview.
  - **History:** every punishment, each with Undo, Shorten or Extend.
  - **Reports:** reports against them, and reports they've sent, with a false-report rate.
  - **Games:** recent rated games (opponent, result, rating change). Click one to **replay it** on the analysis board.
  - **Chat:** chat logs that came in with reports.
  - **Friends:** their friends list.
  - **Possible second accounts:** other accounts that signed in from the same computer
    (from a scrambled computer ID; no personal data).
  - **Notes:** private notes between admins, with the author and date.
- **Actions:**
  - reset name · remove picture · reset rating · **set rating** (with a reason);
  - lift a mute or ban;
  - send a message;
  - **sign them out everywhere**;
  - **delete the account** (needs the Apps Script, with a confirm step).

### 5. Reports (the work queue)
- **Tabs:** Open · Mine · Done.
- **Each report:** the reported player, who reported them, the reason, the note, **the chat from that game**,
  the **move list**, and **Replay** (opens it on the analysis board).
- **Grouping:** several reports about the same player in the same game show as one, with a count.
- **Claim:** "I'm on it" puts your name on it, so two admins don't handle the same report.
- **Decisions:**
  - **Punish:** goes to the offense picker, already filled in from the report's reason;
  - **Dismiss:** with a short reason;
  - **False report:** counts against the reporter.
- **The reporter gets told:** "Thanks, we took action" (or "no action needed"), without naming the punishment.
- **Auto-escalate:** 3 reports in 24 hours, or any report about threats or minors, jumps to the top in red.

### 6. Appeals
- Players appeal from the panel they get when muted or banned. This replaces the placeholder site with a form
  inside the game: what happened, and up to 500 characters.
- **Inbox:** each appeal shows the punishment, the original report, the chat, and the player's history.
- **Accept:** undoes the punishment, with an optional message to the player.
- **Deny:** with a reply. Each punishment can be appealed only once.

### 7. Reviews
- **Names:** famous-player lookalikes, plus every new username from the last 24 hours. Each has **Fine** or **Rename**.
- **Pictures:** a grid of new profile pictures. Each has **Fine** or **Remove** (which counts as an offense).
- **Words:** the most common words the chat filter blocked this week, so you can see what to add to or remove from the list.

---

## ACT

### 8. Punishments
- **Active now:** every mute and ban, with a live countdown, plus End now · Shorten · Extend.
- **Log:** everything ever given, filterable by offense, auto or admin, which admin, and date.
- **Numbers:** punishments per week, how often players do it again, and the most common offenses.

### 9. Messages
- **Send** an in-game message to one player, a selection, or everyone.
- The player sees it in a **new inbox** (a small bell on the main menu).
- **Ready-made texts:** first warning, appeal accepted, appeal denied, thanks for your report.
- **Sent:** everything sent, and whether it's been read.

---

## GAME

### 10. Controls
- **Version:** the latest version and download link, with a "can't save until you confirm the download is live"
  safety check, so you can't lock everyone out by accident.
- **Maintenance mode:** online play off for everyone, with a message. Offline play still works.
- **Switches:**
  - Pause Quick Match;
  - online on/off per mode (for example, turn Atomic off if it has a bug);
  - chat on/off for everyone;
  - new sign-ups on/off;
  - email codes or Firebase link.
- **Limits:** chat speed, the punishment ladder, the rating K-factor. Read now; editable later.

### 11. Announcements
- A **banner on the main menu** for everyone (info, warning or update style), with a start and end time.
- **Scheduled** announcements, like a "Tournament Saturday" banner.
- **"What's new"** notes shown once after an update.

### 12. Leaderboard
- **Hide** a player from the leaderboard (for example, while checking them for cheating).
- **Seasons:** archive the current top 100, then reset. *Later.*

---

## TEAM

### 13. Admins
- **Roles:**
  - **Owner** (you): everything.
  - **Moderator:** reports, punishments up to 30 days, messages.
  - **Helper:** can view and claim reports, and add notes.
- **Add or remove** someone by username, and change their role. Only the Owner can do this.

### 14. Activity log
- **Every admin action** is recorded, and nobody can edit it: who did what, to whom, and when
  (punish, undo, rating change, a switch turned on or off, a message sent).
- Filter by admin, action or player.

---

## SYSTEM

### 15. Rules
- The full punishment list, read-only.
- **Copy public version**, with the Auto/Admin column left out.
- *Later:* edit the steps here, saved in the database, so changing the rules doesn't need a new version of the game.

### 16. Tools
- **Clean up deleted accounts**, by calling your Apps Script from the panel. Only admins can use it.
- **Back up** the database to a file, and **export** players, reports or punishments.
- **Email codes:** how many were sent today, and send a test code to yourself.
- **Check the rules:** confirms the published database rules match the game's version.

### 17. Panel settings
- Toast alerts for new reports (on or off), the sound for them, the default section when the panel opens,
  and how many rows per page.

---

## What the game needs to save (new Firebase entries)

| Entry | For |
|---|---|
| `admins/UID = {role}` | roles (it's `true` now) |
| `adminLog/ID` | activity log (can only be added to, never changed) |
| `adminNotes/UID/ID` | notes on players |
| `reports/…/status, claimedBy, decision` | report queue |
| `appeals/UID/ID` | appeals |
| `inbox/UID/ID` | in-game messages |
| `players/UID/lastSeen, version, device` | last seen, versions, second accounts |
| `players/UID/history` | rating graph |
| `meta/notice, maintenance, switches` | announcements and controls |
| `leaderboardHidden/UID` | hiding from the leaderboard |

Each one gets a rule so that only admins can read or change it; normal players only see their own inbox and appeals.

---

## Build order (the skeleton for updates)

| Update | What gets built |
|---|---|
| **1.4 (with Spell Chess)** | **The shell:** sidebar, top search, all 17 buttons, "coming soon" pages. **Overview** (tiles and needs-attention), **Players**, **Player profile** (Overview, Punish, History, Reports, Notes), **Reports queue**, **Punishments** (active and log), **Controls** (version, maintenance, pause Quick Match), **Activity log**, roles (Owner and Moderator). |
| **1.5** | Appeals (with the form in the game) · Messages and the player inbox · Reviews (names and pictures) · Announcements banner · rating graph and recent games in profiles · report replay |
| **1.6** | Live tab · second-account detection · suspicious-game list (win trading, sudden rating jumps) · auto-escalation · Helper role · charts on Overview |
| **1.7+** | Spectate and end live games · editing the punishment rules in the panel · leaderboard seasons · per-mode switches · backups and exports · deleting accounts from the panel |

---

## Limits to know about
- **Live chat can't be read.** It isn't saved, only what comes in with a report. That protects players' privacy too.
- **Signing someone out, deleting accounts and cleaning up** need the server key, so they go through your Apps Script
  and not straight from the game.
- **The free plan:** the panel downloads the player list when it opens, which is fine up to a few thousand players.
  Charts get worked out when you open them, not stored.
