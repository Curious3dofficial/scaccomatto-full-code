# Scaccomatto 1.3.0

**New in 1.3.0**
- Challenge a friend from your friends list: pick the mode on the left and the clock on the right, and the challenge goes out straight away.
- Busy in a game when a challenge comes in? Press Schedule and the game starts by itself as soon as yours is over.
- If a friend cancels their challenge, the button turns into a red Cancelled instead of staying there.
- New wooden move, capture and check sounds, a new game-over sound, and matching check sounds for the Classic and Minimal piece sets. Checkmate now sounds like a check followed by the end of the game.
- The window at the end of a game opens quietly.
- Usernames are 4 to 12 characters, start with a letter, and can use letters, numbers, - and _. Whatever you type turns lowercase as you go.
- Every box now tells you exactly what's wrong with what you typed, right next to it.
- Names with swear words, or names that pretend to be staff, can't be used.
- The chat stops swear words, links and spam before they're sent, and hides them if someone else tries.
- Mutes and bans: a ban only closes Join Game, so private games and friends' challenges still work. You'll see why, and for how long.
- Quitting a rated game counts as a loss, even if you close the game.
- You can't be matched against your own account, or report yourself.
- If someone is muted or banned during a game, both players see it in the chat.
- When a new version comes out, the game asks you to update before you can carry on.

**Fixed**
- Popups like a friend's challenge sometimes opened as a separate window instead of inside the game.
- The reconnect countdown could stop counting in an online game.

# Scaccomatto 1.2.1

**New in 1.2.1**
- The clock shows hundredths of a second in the last ten seconds, gives a little warning sound when it turns red, and a premove now costs a tenth of a second, like on chess.com.
- The captured pieces next to each name now use your piece set, and when you step back through the moves they show what had been taken by then.
- Stepping back over a capture now brings the taken piece back onto its square instead of it just appearing.
- New sounds for starting a game and Game Review, and Back and Cancel buttons now sound like going back.
- Esc closes popups and leaves the Import PGN and Analysis screens.
- In Analysis, the arrow keys step through the moves again, and the evaluation bar shows 1-0, 0-1 or ½-½ when the game is over.
- Game Review is for normal chess games; for the variants the button is greyed out.
- Your win rate bar counts up smoothly, and only when you open your account from the main screen.
- A frosted-glass title bar and friendlier settings and eye icons.
- The Eyes, Skulls and Prmi piece sets are taking a short break. They'll be back soon.
- Making an account now sends a 6-digit code to your email instead of a link: just type it into the game.
- Internet games now need an account, so everyone you meet online has a name and a rating.

**Fixed**
- En passant was sometimes allowed when it left your own king in check.
- After a pawn promoted to a rook in a corner, the game could still think the other side was able to castle there.
- In Atomic, a pawn that captured while promoting blew up, but the new queen appeared anyway.
- Duck chess: the clock now switches over once the duck has landed.
- Three-check rings and the Atomic blast cloud run more smoothly.

# Scaccomatto 1.2.0

**New in 1.2.0**
- Country flags: pick your country in Settings > Online Play and your flag shows at the end of your name in online games. You can also choose not to show one.
- Titles: players rated 2200 and up get a CM, FM, IM or GM tag next to their name, in games, on player cards and in your friends list.
- New players now start at a rating of 200 instead of 1200.
- Focus mode: hides your opponent's name, rating, title, flag and picture so you can just play the board. Turn it on in Settings or from the in-game settings panel.
- Turn reminders: in online games longer than an hour, you get a notification when it's your move and the game isn't in front.
- Your friends and blocked players lists now show everyone's picture and whether they're online.
- Storage & Data: move where the game keeps its files, save your settings to a file and load them on another computer, see and remove saved games, or clear everything and start fresh.
- Seven new piece sets: Chessnut, Spatial, Papercut, Cburnett, Eyes, Skulls and Prmi (cats!).
- Help and About now open as a book you can flip through, and you can select and copy its text.
- Atomic: bigger explosions with their own sound, a cleaner move list, and a game that ends with the king blown up is marked with a *.
- When a king captures and the game ends, the result badge now appears on the square it captured on.
- The menu music now fades out smoothly when a game starts, in every mode.
- Switching between light and dark mode now crossfades instead of jumping.
- Open dropdown lists let you type to jump to an option (handy for the country list).
- The timeout badge now shows again when you step back to the last move.
- Fixed long profile names being cut off, and flags and pictures not showing for some online opponents.

**Play**
- Seven variants: Classic, Chess960, King of the Hill, Three-check, Atomic, Fog of War and Duck Chess. Spell Chess is coming in a later update.
- Play against the bots Gary, Theo, Dex and Margot, each with their own style and story. Levi unlocks in a later update.
- Watch two bots play each other in Spectate.
- Play a friend anywhere: host a game and send them the six-letter code. On the same Wi-Fi it connects directly; otherwise it goes over the internet.
- Join Game finds you an opponent online who picked the same variant and clock.
- Play a friend on the same computer, too.

**Accounts (optional)**
- Sign in with your email or Google. You can still play everything as a guest.
- Pick a name, a picture and a country that opponents see.
- Get a rating from Join Game matches against other signed-in players, and climb the leaderboard. Private games with a code are never rated.
- Add friends, see who's online, and challenge them straight into a game.
- Your achievements and settings follow you to any computer you sign in on.
- Delete your account any time from Settings > Privacy.

**Learn**
- Analysis board with engine lines and an opening explorer.
- Game Review marks the best moves and the mistakes in any finished game.
- Set up any position and analyse it.

**Everything else**
- Achievements, ten piece sets, board themes, and light and dark mode.
- Four menu themes that play in turn, or pick your favourite.
- Keyboard shortcuts throughout: arrow keys on the menus, Esc to go back, M to mute.
- No ads and no tracking. The privacy page in Settings > About says exactly what an account keeps.

**Install**
- Windows: run the `.exe`. If Windows warns you, click *More info*, then *Run anyway*.
- Linux: `sudo apt install ./scaccomatto_1.2.1_amd64.deb`
