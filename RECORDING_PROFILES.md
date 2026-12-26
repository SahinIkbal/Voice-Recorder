# Recording profiles

Open **Recordly → Recorder** and grant microphone, notification and recording folder access. Use the **Audio | Video** chips to switch capture mode (and **Back / Front** for video). Tap **Record**, then tap **Save** (the checkmark). Open **Player** and tap the new recording to check playback. Video recordings (MP4) appear with a 🎬 badge and open in your device's video player. The center button pauses and resumes an active recording. **Discard** asks before removing it.

Tap **Profiles** above the waveform, or open the settings gear and choose **Recording profiles**. Tap a name to activate a profile, or use **Edit** to change its settings without switching. **Add preset** and **New profile** create and activate a profile (including **Quick Video (Back)** and **Video Note (Front)** presets). Each profile can record either **Audio** or **Video (no viewfinder)**. Audio quality applies immediately; use **Save profile** for other fields. Older installations keep their preferences under Default.

A preset creates its own subfolder beneath the selected folder. A custom profile initially shares the selected folder. Choosing a different folder in the profile editor leaves existing files in place. The player lists the current root and subfolders created by this recorder under that root. Profiles sharing a root share that library.

For example, select Meetings, use `{year}/{month}` under Subfolders and `{profile}_{date}_{time}_{counter}` under Filename. Leave out the extension. The preview uses a sample duration of 95 seconds. Counters advance at recording start, so discarded takes can leave gaps. Duration is substituted after stopping if the storage provider supports renaming. The title defaults to the profile name. Zero disables each automatic stop option. WAV is mono, 48 kHz, 16-bit PCM with a 44,000-second ceiling to fit a standard WAV file.

## Headless video (no viewfinder)

Recordly records MP4 (H.264 + optional AAC audio) directly via Camera2 to `MediaRecorder`'s input surface without opening any viewfinder, preview window, or overlay. Grant camera permission (and microphone permission if audio is enabled).

- Configure **Camera lens** (Back / Front), **Resolution** (480p / 720p / 1080p / 4K), **Frame rate** (24 / 30 / 60 fps), **Video bitrate** (Auto / 2 / 4 / 8 / 16 Mbps), **Include microphone audio**, **Video stabilization**, and **Torch on (back camera)** in each video profile.
- Toggle **Torch** mid-recording from the Recorder screen, a Custom bar slot, or the active session notification.
- Android's camera/microphone privacy indicator and persistent foreground notification remain visible while recording.

## Widget studio

Open **Widget studio** from the recorder, settings, or profile list. Switch between **Idle**, **Rec**, and **Pause** in the preview without using the microphone or camera, and cycle the preview backdrop (**Dark / Light / Indigo / Teal**) to check contrast and transparency. The layout selector previews all eight widget layouts (**Switcher, Controls, Pinned, Dashboard, Video, Custom, Custom+, Audio+Vid**). By default **Apply** changes all eight layouts. Select a placed widget from **All widgets** to give it a separate style. **Use defaults → Apply** returns that widget to the shared settings.

- **Style presets**: One-tap themes (**Recordly, Glass, Outline, Stealth, Cinema, Ocean, Sunset, Mono**).
- **Custom bar builder**: Configure each of the 5 slots shared by **Custom bar** and **Custom + switcher** with Audio Rec, Video (Back/Front), Pause/Resume, Bookmark, Elapsed Clock, Level Meter, Prev/Next Profile, Prev/Next Audio Profile, Profile Picker, Flip Camera (Back/Front), Toggle Audio/Video, Torch, Open App, any specific Audio or Video profile, or Empty (hidden). **Audio Rec** and **Video (Back/Front)** always use the currently active profile; pinned `profile:` slots always launch that specific profile. Also configure **Custom+: cycle audio profiles only** (also respected by **Audio + Video**) and the **Custom+ bottom-row button** (**Auto, Mode, Lens, Torch, Clock, Hide**).
- **Shape & style**: Button style (**Solid, Tinted, Outline, Minimal**), height (**Slim, Regular, Fill**), corner radius (**Square, Soft, Round, Pill**), opacity (25–100%), and spacing gap (0–10 dp).
- **Border & card**: Button border (**None, Thin 1dp, Bold 2dp**) with auto or custom color, plus optional rounded outer container card with opacity (0–100%), padding (0–12 dp), and color.
- **Colors**: Background, Audio start, Video start, Stop/Recording, Paused, profile color override, and auto/custom text color.
- **Labels & icons**: Icons-only mode, icon set (**Minimal, Classic, Media, Emoji**), independent profile name/icon toggles, chevron toggle, timer on Stop button, and custom captions for audio, video, pause, resume, and bookmark.
- **Typography & meter**: Text size (10–17 sp), font style (**Regular, Medium, Bold, Mono**), all caps, and level meter style (**Bars, Dots, Blocks, Percent**).
- **Widget elements**: Show/hide Switcher arrows and individual Controls cells (clock, meter, pause, bookmark).
- **Tools & backup**: Copy or import widget style JSON via the clipboard, and link to the classic standalone microphone widget.

## Controls

Tap **Widget studio → How to add** on the Recorder screen for instructions. To place a widget, hold an empty space on the home screen, choose **Widgets → Recordly**, then drag a widget to the home screen. On Android 13 and later you can request either tile via **How to add**.

* **Pinned recorder (1×1)** starts its chosen audio or video profile or stops a take made with it.
* **Profile switcher (4×1)** changes the active profile with the arrows. Tap the name for a picker.
* **Recording controls (4×2)** shows elapsed time and a level meter. Tap Mark during recording, then tap the flagged title in the player to jump to a timestamp. Bookmarks are local and linked to the file location.
* **Profile dashboard (4×2)** lets you choose up to four distinct audio or video profiles in order. Add profiles first, then place the widget.
* **Quick video (2×1)** starts headless back or front camera video recording with no viewfinder opened, then switches to Stop, timer, Pause, and Mark while recording.
* **Custom bar (4×1)** renders up to 5 customizable slots configured in **Widget studio → Custom bar builder**.
* **Custom + switcher (4×2)** puts the 5-slot custom bar on the top row and a profile switcher (`‹`, active profile picker with video lens hint, `›`) plus a smart action button (**Auto: Torch while recording video, Clock while recording audio, Back/Front lens flip on video profiles, Quick back video on audio profiles**, or override to Mode / Lens / Torch / Clock / Hide) on the bottom row. Enable **Custom+: cycle audio profiles only** in Widget studio to skip video profiles when pressing `‹` / `›`.
* **Audio + Video (4×2)** gives four dedicated buttons on the top row (**Audio**, **Back**, **Front**, and **Open / Pause / Resume** — opens Recordly when idle and switches to Pause/Resume while recording) and just a full-width profile switcher (`‹`, active profile picker, `›`) on the bottom row. **Audio** always records audio with the active profile even if the profile is in video mode.
* In your phone's Quick Settings editor add **Record audio** or **Record video**. Tap either tile to start or stop. Long press opens profiles on devices supporting tile preferences.

Switching profiles during a take changes the next recording. The current file and Automate preference stay with the starting profile.

## LlamaLab Automate

Enable **Notify LlamaLab Automate after a successful save** in each desired profile and save. In Automate build a listener with these connections.

1. Connect Flow beginning to Broadcast receive.
2. Set the action to `org.fossify.voicerecorder.RECORDING_SAVED` and leave other filters blank. Set the Broadcast extras output variable to `extras`.
3. For a quick test, connect to Log append and use the expression `extras["filename"]`. For an existing flow, use Flow start and pass `extras` as the payload. In the receiving Flow beginning set the Payload variable to `take` and read `take["filename"]`. Branch on `extras["profile"]` or `extras["media"]` (`"video"` for video saves) to choose different flows.
4. Connect the last block of the listener back to Broadcast receive and start the listener once.

The only broadcast goes to the Automate package. It contains `filename` (including extension), `path`, and `profile` (plus `media` and `camera` for video saves). It does not grant media access. Automate needs its own storage permission to read files. Delivery requires the listener to be running. A stopped listener does not receive earlier events. Treat incoming extras as untrusted since other apps can send broadcasts with the same action.

## Device checks

Record with two profiles and confirm names, folder selection and the listener log. Switch during a take, pause, resume, mark and stop. Expect one event for the starting profile and a playable file. Cancel another take and confirm there is no event. Turn the integration off and repeat. Test the duration and quiet limits separately with short recordings. Verify an existing file is preserved if a name repeats. For video, test Back and Front lenses from both the app and the Quick Video / Custom bar widgets and the Record video tile, verifying zero viewfinder opens, orientation is upright, pause/resume works, torch toggles cleanly on rear camera, and the MP4 plays in the Player tab.
