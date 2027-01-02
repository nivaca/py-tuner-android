# Changelog

All notable changes to py-tuner for Android, the Android version of
[py-tuner](https://github.com/nivaca/py-tuner). The source is on
[GitHub](https://github.com/nivaca/py-tuner-android).

## 1.6 — 2027-01-01

- The F-Droid repository is now at `https://nicolasvaughan.org/fdroid/repo`,
  on GitHub Pages; the old address on Codeberg is no longer updated. Its key
  is the same, but it has to be added again in F-Droid.
- `tools/zenodo.py` collects the deposit in `build/zenodo/`, no longer in
  `dist/`, which keeps only the release; `upload --resume` finishes a
  draft whose upload was cut, and sends only the files that are missing.
- The Zenodo deposit holds the source of the tag as a `.zip`
  (`py-tuner-android-VERSION-source.zip`, made by `git archive`), with its
  signature, a signed `SHA256SUMS` and the public key; before, it was a
  `.tar.gz`. `tools/zenodo.py` still takes a deposit with a `.tar.gz`, as
  older drafts have.
- The release script (`tools/release.py`) makes the tag with
  the address of the signing key as the tagger's, so that GitHub shows
  the tag as verified.
- The documentation was revised, in English and in Spanish: plainer wording,
  no contractions, and curly quotes in the Spanish.

## 1.5 — 2026-12-08

- A steadier and more precise reading on real strings, the same analysis
  as py-tuner's. The fundamental of a real string often wavers by a few
  cents (its two planes of vibration beat), while its upper partials hold
  still; and fitted in a single frame, the pitch and the inharmonicity
  trade off one against the other. The app now learns, over the frames of
  the note sounding, the string's inharmonicity and how steady each of its
  partials is, and trusts the steady ones more. On real guitar recordings
  the reading moves 40 % less from one frame to the next, with no more
  false notes.
- A fading note is read for longer. The fixed level under which sounds are
  ignored is now -80 dBFS (it was -60), and a sound must stand 6 dB over
  the room's learned noise (it was 10). That margin is a new setting,
  "Over the noise (dB)". Settings that still have the old -60, which came
  with the app, take the new level. A pluck must now pass the same gate,
  so a bump in the room's noise is not taken for one.

## 1.4 — 2026-12-01

- The source and the releases are on GitHub only; the Codeberg repository
  is no longer kept up to date (the F-Droid repository stays where it is).

## 1.3 — 2026-11-29

- A tuning fork, a note that sounds until it is stopped: the button with a
  tuning fork starts it on the note of the reference tone (the locked
  string, or the note shown, or A4), and while it sounds a row lets you
  choose its note (A, A♯, B...) and its octave, or move it a semitone with
  ♭ and ♯. It follows another string locked, the reference A, the offsets
  and the capo without a break in the sound, and has two weak harmonics,
  so that the low strings of a double bass are heard through the phone's
  loudspeaker. It stops when the app is left.
- The buttons of the tone and the fork are icons (a quarter note and a
  tuning fork), and the settings are a gear in the top bar.

## 1.2 — 2026-11-28

- Low notes through a phone's microphone, such as the low E of a bass,
  are read at once after the pluck and are no longer lost while they fade.
  The microphone leaves the fundamental of a low string weak, and the
  string's sharp upper partials made the sound look less periodic than it
  is: the clarity is now judged again on the lower partials of the pitch
  found. The level that the noise gate compares is measured only in the
  band of the notes, where the room's noise is lower.
- The level meter shows that level in the band of the notes, which in a
  noisy room is some decibels under the former one.

## 1.1 — 2026-11-27

- A steady response for the double bass, as in py-tuner (Settings >
  Response): the first half second of each pluck is left out while the
  note stays shown, the reading averages at least 1.5 s, the needle moves
  more slowly, and with an instrument's strings the faint tail is still
  read. The normal response is unchanged.

## 1.0 — 2026-11-27

The first version: py-tuner 0.3.0 on Android.

- The analysis of py-tuner, written again in Kotlin: the coarse period by
  McLeod's method, the choice of the octave by the harmonics, and the fine
  frequency from every partial, with the string's inharmonicity; the steady
  reading, the onsets, the note held past halfway and the noise floor
  learned from the room.
- Guitar, bass, double bass and violin with their tunings, a chromatic
  mode, your own tunings, and a string locked with its button.
- The needle (linear or fine), the real strobe (vernier or harmonics), the
  history of the deviation and the spectrum with its peaks named.
- The reference A from 380 to 480 Hz, note offsets, transposition, a capo
  and a reference tone.
- The sound taken unprocessed where the phone allows it.
- The settings of py-tuner, copied to it and imported from it.
- In English and Spanish.
