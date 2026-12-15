# Recording profiles

Open **Recordly → Recorder** and grant microphone, notification and recording folder access. Tap **Record**, speak for a few seconds, then tap **Save** (the checkmark). Open **Player** and tap the new recording to check playback. The center button pauses and resumes an active recording. **Discard** asks before removing it.

Tap **Profiles** above the waveform, or open the settings gear and choose **Recording profiles**. Tap a name to activate a profile, or use **Edit** to change its settings without switching. **Add preset** and **New profile** create and activate a profile. Tap **Audio quality** in an editor to change format, bitrate, sample rate and microphone for that profile. Audio changes apply immediately. Use **Save profile** for edits to the other fields. Older installations keep their preferences under Default.

A preset creates its own subfolder beneath the selected folder. A custom profile initially shares the selected folder. Choosing a different folder in the profile editor leaves existing files in place. The player lists the current root and subfolders created by this recorder under that root. Profiles sharing a root share that library.

For example, select Meetings, use `{year}/{month}` under Subfolders and `{profile}_{date}_{time}_{counter}` under Filename. Leave out the extension. The preview uses a sample duration of 95 seconds. Counters advance at recording start, so discarded takes can leave gaps. Duration is substituted after stopping if the storage provider supports renaming. The title defaults to the profile name. Zero disables each automatic stop option. WAV is mono, 48 kHz, 16-bit PCM with a 44,000-second ceiling to fit a standard WAV file.

## Widget studio

Open **Widget studio** from the recorder, settings, or profile list. Switch between Idle and Recording in the preview without using the microphone. The layout selector changes the example shown. By default **Apply** changes all four layouts. Select a placed widget from **All widgets** to give it a separate style. **Use defaults → Apply** returns that widget to the shared settings.

- **Shape & size** offers 30 dp Slim, 42 dp Regular and Fill. The switcher requests a 32 dp minimum height. The launcher chooses its final grid size and can still reserve a complete row. Slim leaves room around the buttons for tapping.
- **Colors** controls the panel and start/stop buttons. Turn off profile colors to use the start color on the dashboard and pinned controls.
- **Labels** accepts short custom captions, icons only, or profile icons in place of names. The active recording notification and Android privacy indicators remain in place.
- **More controls** adjusts text size, opacity, pause, resume and bookmark captions. The classic standalone microphone has its own color settings.

## Controls

Tap **Widget studio → How to add** on the Recorder screen for instructions. To place a widget, hold an empty space on the home screen, choose **Widgets → Recordly**, then drag a widget to the home screen. On Android 13 and later you can request the tile via **How to add → Quick Settings tile → Add tile**.

* **Pinned recorder** starts its chosen profile or stops a take made with it.
* **Profile switcher** changes the active profile with the arrows. Tap the name for a picker.
* **Recording controls** shows elapsed time and a level meter. Tap Mark during recording, then tap the flagged title in the player to jump to a timestamp. Bookmarks are local and linked to the file location.
* **Profile dashboard** lets you choose up to four distinct profiles in order. Add profiles first, then place the widget.
* In your phone's Quick Settings editor add **Record audio**. Tap it to start or stop. Long press opens profiles on devices supporting tile preferences.

Switching profiles during a take changes the next recording. The current file and Automate preference stay with the starting profile.

## LlamaLab Automate

Enable **Notify LlamaLab Automate after a successful save** in each desired profile and save. In Automate build a listener with these connections.

1. Connect Flow beginning to Broadcast receive.
2. Set the action to `org.fossify.voicerecorder.RECORDING_SAVED` and leave other filters blank. Set the Broadcast extras output variable to `extras`.
3. For a quick test, connect to Log append and use the expression `extras["filename"]`. For an existing flow, use Flow start and pass `extras` as the payload. In the receiving Flow beginning set the Payload variable to `take` and read `take["filename"]`. Branch on `extras["profile"]` to choose different flows.
4. Connect the last block of the listener back to Broadcast receive and start the listener once.

The only broadcast goes to the Automate package. It contains filename (including extension), path and profile. It does not grant audio access. Automate needs its own storage permission to read files. Delivery requires the listener to be running. A stopped listener does not receive earlier events. Treat incoming extras as untrusted since other apps can send broadcasts with the same action.

## Device checks

Record with two profiles and confirm names, folder selection and the listener log. Switch during a take, pause, resume, mark and stop. Expect one event for the starting profile and a playable file. Cancel another take and confirm there is no event. Turn the integration off and repeat. Test the duration and quiet limits separately with short recordings. Verify an existing file is preserved if a name repeats.
