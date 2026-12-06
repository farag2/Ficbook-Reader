# FicReader

An unofficial ad-free client for reading ficbook.net. A personal build for Android 17 (minSdk 37, targetSdk 37).
The app interface is in Russian.

## Features
- **Catalog**: categories, fandoms (paged), popular fandoms, universes, new and popular works inside a fandom, originals.
- **Search** by title. If you paste a link to a work, it opens right away.
- **Work page**: rating, direction, status, fandom, pairings, tags (spoilers are hidden), description, notes, table of contents.
- **Reader**: 5 page themes, 3 fonts, font size, line spacing, first-line indent, justification, hyphenation,
  full-screen mode (a tap on the text shows the bars), paging with the volume keys, the screen stays on,
  the position is saved automatically, a button to go to the next part.
- **Account**: login through the site window (WebView). The login and password are entered on ficbook.net itself, and cookies are shared with the app.
  - Like, follow (waiting for updates), mark as read, add to collections and remove from them, create a collection.
  - The **Favorites** tab: your collections as separate tabs (the favorites collection first, then the read-later one, the rest in the site's order), followed by liked, followed, read and visited works. New collections appear automatically.
- **PDF**: the download button on the work page puts all parts into one file and saves it to the app's folder in Downloads. If the connection drops or the site asks for a "browser check", the downloaded parts are kept and the download resumes from the same place.
  The page is narrow, sized for a phone screen: at full width the font is large. The file has a title page,
  every part starts on a new page, and words are hyphenated.
- **History**: where you stopped in each work.
- **No ads**: native screens have none at all, and in the site window (login, Cloudflare check, "open on the site")
  requests to ad networks are blocked, while ad blocks and the "install the app" banner are hidden (`ui/screens/AdBlock.kt`).
- Promoted works (the "hot work" badge, promo blocks) are hidden (this is configurable).
- If Cloudflare asks for a check, the site window opens, and after the check the app carries on.

## Build
You need JDK 21 in `%USERPROFILE%\AndroidTools\jdk21` and the Android SDK (platform 37.2, build-tools 37).
The SDK path is taken from `local.properties` or `ANDROID_HOME`, otherwise from `%LOCALAPPDATA%\Android\Sdk`.

```powershell
.\build.ps1
```
The script sets `JAVA_HOME` and a short `TEMP` (otherwise the JDK cannot open a loopback socket) and builds the release variant.
The APK is copied to the Desktop (`FicReader-<version>.apk`, signed with the debug key, which is enough for a personal install).
Then the script cleans the build cache: `build/`, `.gradle/configuration-cache`, `.kotlin` and the Gradle build cache.
The dependency cache and the SDK are kept.

Install over USB (USB debugging must be enabled on the phone):
```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r "$env:USERPROFILE\Desktop\FicReader-1.8.apk"
```

`ficbook.net/readfic/...` links can open in the app. To allow that, open the app's system settings,
go to "Open by default", choose "Add link" and select ficbook.net.

## GitHub release
The `.github/workflows/release.yml` workflow builds the release APK on GitHub and attaches it to a release
as `FicReader-<version>.apk`. The version is taken from `versionName` in `app/build.gradle.kts`.

- Push a tag with the version number: `git tag v1.8`, then `git push origin v1.8`. The tag must match `versionName`.
- Or run it manually: the Actions tab → Release → Run workflow. The `v<version>` tag is created automatically.

If a release with that tag already exists, its APK is replaced.

Signing: without the `DEBUG_KEYSTORE_BASE64` secret every build on GitHub is signed with a new temporary key,
and such an APK cannot be installed over an already installed app. To make the signature match the local build,
store your debug key in a repository secret once:
```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.android\debug.keystore")) | gh secret set DEBUG_KEYSTORE_BASE64
```

## Emulator
The `Android17` AVD (Android 17, x86_64) runs on Windows Hypervisor Platform. Hyper-V does not have to be turned off, and AEHD/HAXM are not needed.
```powershell
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -avd Android17
```

## Parser tests
`app/src/test/.../ParserTest.kt` checks the parsing of saved site pages. Point `FICBOOK_FIXTURES` to
a folder with the HTML files (`fandom.html`, `fic.html`, `part.html`, `search.html`, `cat.html`, `home.html`, `universe.html`):
```powershell
$env:FICBOOK_FIXTURES = "C:\path\to\html"; .\gradlew testDebugUnitTest
```

## Structure
- `data/Http.kt`: OkHttp with the WebView cookies and the same User-Agent; detects Cloudflare checks and login pages.
- `data/Parser.kt`: HTML parsing (jsoup), turning chapter text into styled paragraphs.
- `data/Repository.kt`: page loading and actions (`/api/fanfic/mark`, `/fanfic_follow/*`, `/fanfic_read/*`, `/ajax/collections/*`).
- `data/Pdf.kt`: PDF generation (`PdfDocument` + `StaticLayout`) and saving through MediaStore.
- `data/Store.kt`: settings and history (DataStore).
- `ui/`: Jetpack Compose + Material 3, a warm "bookish" palette or Material You.
