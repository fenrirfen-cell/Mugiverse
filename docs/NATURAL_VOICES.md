# Natural voices (Library read-aloud)

Owner, Dec 23: better voices inside the Library itself, no other app, and a way to turn them off. Off until downloaded.

- Code: tsundoku `ui/reader/tts/` (`NaturalText` pure and tested, `NaturalEngine` ONNX, `NaturalSpeaker` playback, `NaturalVoices`
  download/delete/samples), the list in `VoiceList.kt`, wired in `TtsController`.
- Model: Supertonic 3 int8 (sherpa-onnx build), 129 MB download, about 145 MB on the phone in `noBackupFilesDir/natural-voices`. Size and
  SHA-256 are pinned. It runs on the ONNX Runtime the Library already ships (bubble finder), so no new native library.
- Ten voices (ids 0-4 women, 5-9 men; the names are ours). Samples are in `assets/natural_voices/<id>.ogg`.
- The phone's own voice takes over for Chinese and other scripts the model can't read, and whenever the engine or the sound fails.
- 5 steps per piece, 8 once the phone has shown it keeps up. The voice itself speaks 0.75x to 1.3x; beyond that `PlaybackParams` stretches
  (pitch 1), which also makes a change work at once.
- Checked on a computer with the real model (speech recognition on the output) and a simulated player. Speed on a real phone: not yet known.
- One list (owner, Dec 23, after r903: "why is it not together?"): Listen → Voices, and the same list in the reader settings. The marked voice
  is the one that reads; no separate switch. Downloading never changes the voice. A sample pauses the chapter (`NaturalVoices.onSample`).
- No pitch for these voices (owner, Dec 23: "sounds like Alvin and the chipmunks"). The phone voice has its own, under a new key that starts at 1.0.
- The phone voice gets the whole chapter at once and keeps the settings of that moment, so `onSettingsChanged` starts the paragraph again when speed,
  pitch or voice change (they only worked from the next chapter before). With no voice picked it is Android's `defaultVoice`.
