# Email codes: setup (about 10 minutes, free)

New accounts confirm their email with a 6-digit code instead of a link. The code is sent
by a small Google Apps Script that runs on Google's computers for free and sends the email
from your Gmail. Until it's set up, the game keeps sending Firebase's link, so nothing breaks.

1. Go to https://script.google.com while signed in as alekhinestudios@gmail.com and click
   **New project**. Name it "Scaccomatto email codes".
2. Delete what's in `Code.gs` and paste in everything from `Code.gs` in this folder. Save.
3. Get the secret key for Firebase. In the Firebase console, open the
   scaccomatto-multiplayer project, then **Project settings > Service accounts > Generate
   new private key**. A .json file downloads.
   Keep this file secret. Don't send it to anyone (Claude included) and don't put it in the
   game's folders or on GitHub.
4. Back in Apps Script, click **Project Settings** (the cog), scroll to **Script properties**
   and add two:
   - `FIREBASE_API_KEY`: the `apiKey` value from the game's firebase.properties.
   - `SERVICE_ACCOUNT`: open the downloaded .json file in a text editor, copy all of it and
     paste it in as the value.
   Then delete the downloaded .json file from your computer.
5. Go back to the editor, pick **setupCheck** in the function list at the top and click
   **Run**. Google asks for permission (to send email as you and to connect to Google
   services). Allow it. The log should say "All good".
6. Click **Deploy > New deployment**, choose the type **Web app**, and set:
   - Execute as: **Me**
   - Who has access: **Anyone**
   Click **Deploy** and copy the **Web app URL** (it ends in `/exec`).
7. Send that URL to Claude (it isn't secret). It goes into the game, and new accounts get
   codes from the next build on.

Limits: a free Gmail account sends about 100 emails a day. Each player can ask for a new
code every 45 seconds and 10 a day; a code works for 10 minutes and allows 5 wrong tries.

## Account deletion (added later)

Deleting an account now asks for a 6-digit code from the same service. When today's emails
are used up, the game asks Firebase to send a link instead, and clicking it opens this web
app. For that fallback to work, do these once:

1. In Apps Script, paste in the new `Code.gs`, then **Deploy > Manage deployments**, click the
   pencil on the existing deployment, set **Version** to **New version** and **Deploy**.
   (Keep the same deployment so the URL doesn't change.)
2. In the Firebase console, **Authentication > Sign-in method > Email/Password**, turn on
   **Email link (passwordless sign-in)** and save.
3. In **Authentication > Settings > Authorized domains**, click **Add domain** and add
   `script.google.com`.

The link email Firebase sends is its standard "Sign in to ..." email. Clicking its link is
what confirms the deletion (the game says so on its screen).
