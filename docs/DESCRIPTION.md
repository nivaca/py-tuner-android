How py-tuner for Android was made
=================================

py-tuner for Android is a tuner for guitar, bass, double bass and violin,
with a chromatic mode for any other instrument, on an Android phone.
Nicolas Vaughan made it in November 2026, as the Android version of
py-tuner 0.3.0, his tuner for the desktop (Python, numpy and Qt), made the
same month: the analysis of py-tuner was translated into Kotlin, and the
window was written again for a phone; the current one is 1.1. Here I
explain how it was made, in six stages.

py-tuner for Android is free software, under the GNU General Public
License, version 3 or later. It carries only the Kotlin standard library
(Apache License 2.0); everything else it uses is part of Android.
`docs/THIRD-PARTY.md` lists it, with the tools that build the app and the
free tuners whose ideas py-tuner, and so this app, took.

Nicolas Vaughan is Associate Professor of Literature at the School of Arts
and Humanities of the Universidad de los Andes, Bogotá, Colombia.


1. Kotlin, not Python
---------------------

The first question was whether to keep Python, as py-words does on Android
with Chaquopy. py-tuner needs numpy for every Fourier transform and for the
fit of the harmonics, and numpy with Python would have made an APK of some
thirty megabytes, for one architecture at a time, which suits neither
F-Droid's own repository nor a tuner that must answer forty times a
second. Its window, made for a mouse and a keyboard, had to be made again
in any case. So the analysis went to Kotlin, without native code: the APK
is small (under 200 KB) and runs on every phone, whatever its processor.

The modules were translated one by one, keeping their names, their
constants and their comments: `notes.py` became `Notes.kt`, `pitch.py`
`Pitch.kt`, and so on with the instruments, the stabilizer, the strobe,
the noise floor, the tuner, the display and the tone. The design was
already right and had been measured against synthetic strings and real
recordings; the port was to change it as little as possible, so that what
was said of py-tuner's precision would also be true here.


2. The analysis without numpy
-----------------------------

What numpy gave for free had to be written. The Fourier transform
(`Fft.kt`) is a radix-2 transform, and a real signal of N samples is
transformed as a complex one of N/2 and then separated, which halves the
work; the tables of its twiddles are kept by size, since the same sizes come
back forty times a second. numpy transforms any length, and this one only
powers of two: in the one place where py-tuner takes the spectrum of a frame
of any length (the median of the spectrum, which says where the noise is
when the harmonics are chosen), the frame is padded with zeros to the next
power of two, which gives the same scale.

The exact peak of each harmonic is found by Newton's method on the
transform in continuous frequency, as in py-tuner, with the phasors built
from a coarse grid and a fine one; the harmonics do not depend on each
other, so they are solved in parallel, one per core of the phone. The fit
of f0 and of the inharmonicity B, which py-tuner does with numpy's least
squares, is done by Gram-Schmidt on its two columns, which keeps the digits
that the normal equations would lose. The background of the spectrum (the
lower quartile around each bin) is found by a selection and not by sorting
each window.

The tests of py-tuner were translated with the code: the open strings of the
four instruments, from the B0 of a five-string bass to the E5 of the violin,
each frame within a tenth of a cent at 40 dB of signal to noise; noisy
strings, unbiased; the weak and the missing fundamental; the octave errors;
the strobe that moves one stripe a second per cent. They passed the first
time, all but one: the average of twenty noisy values, which py-tuner
expects within a tenth of a cent, came to more than that with Java's random
numbers. A tenth is a little more than one standard error of that mean,
and numpy's seed had passed by chance; the test now asks for two tenths.


3. On the phone
---------------

On the user's phone, a Moto g55 (Android 16), a frame of the chromatic mode
took 38 ms at first, measured without a window (the analysis run by
`app_process` from the debug APK), where py-tuner analyses every 25 ms.
Most of it was in three places. The high-pass filter, which py-tuner pads
with as many zeros as the frame has samples, so that it does not wrap
around, worked on a transform of 131,072 points; the filter's response
dies within about four periods of its corner, so the padding is now that
long, and the transform half as large. `Math.hypot`, which Java computes
with care for values that would overflow, is several times slower than a
square root on Android, and none of these values overflows. And the
quartiles of the background were sorted. With these, and the NSDF of the
coarse step kept for the periodicity instead of computed twice, a frame
takes 12 ms for the violin, 17 for the guitar and 23 to 25 for the
chromatic mode and the bass. py-tuner waits after each frame for the next
multiple of 25 ms; on a phone a frame can take a little more than that, and
it would then wait almost a whole one more, so here the next frame starts
25 ms after the last one began, or at once if it is late.

The microphone of a phone is made for the voice: the system controls its
gain and suppresses its noise, which change the level from one moment to
the next and take away the quiet tail of a note. The app asks for the
sound unprocessed where the phone has it, and otherwise for that of voice
recognition, which has neither; the setting Input gives back the usual
microphone.


4. The window
-------------

The window is laid out as that of py-tuner: the instrument, the tuning and
the reference A at the top; the note, the cents and the frequencies in the
middle; the needle, the strobe, the history and the spectrum below them; and
the strings and the level at the foot. The drawings (`Views.kt`) are those
of `widgets.py`, with the same colours, drawn on Android's canvas, light or
dark as the phone is set. What a mouse does on the desktop is done here with
the finger: the reference A has − and + (0.1 Hz, or 1 Hz held) and a touch
on its value for the usual ones or another; the help that the desktop shows
when the mouse rests on a control is written under it in the settings, since
a finger does not rest.

The settings are those of py-tuner, with its names and its values, and they
are kept as the same JSON. That made it cheap to pass them both ways: the
settings can be copied to the clipboard as py-tuner's `settings.json`, and
that file pasted in. The user's own tunings, which on the desktop are written
by hand in that file, have here a small editor of one line each. What the
desktop has and the phone does not (the terminal, the command line, the WAV
files, the choice of a sound card) was left out. The texts in Spanish are
those of py-tuner's translation, and so are the names of the instruments
and tunings.


5. The release cycle
--------------------

The tools of the release were taken from Slowdown, my Android version of
py-slowdown: one command publishes a version from the changelogs, builds the
APK from its signed tag, signs it and its sums with the key of py-tuner,
checks every signature with only the public key, releases it on GitHub and
Codeberg, puts it in my F-Droid repository and publishes the source on
Zenodo. It was changed so that the first time it releases the version
written in the build, 1.0, instead of the next one. The app has its own
Android signing key, kept out of git. The recipe for F-Droid's own
repository is in `fdroid/`, with the texts and the icon of the store in
`fastlane/`.


6. A steady response for the double bass
----------------------------------------

My acoustic double bass never gave a quiet reading: the needle wandered
some cents while the string sounded.  In py-tuner I found that the
analysis was not at fault but the string itself, which starts sharp when it
is plucked and goes down as it fades, and I added a steady response there
(its own description tells how it was measured).  The same change came here,
translated line by line: `Stabilizer.kt` leaves out the first half second
of each pluck, counted from the first onset of the pluck, and keeps the
note that was sounding meanwhile; the grace for a new string after a pluck
ends once the pluck's own note is taken; and a note that rises from silence
without a pluck waits 0.3 s.  `Tuner.kt` averages at least a second and a
half and, with an instrument's strings, lowers the clarity a frame needs
from 0.75 to 0.6, so the tail is still read while the other strings ring.
The needle follows the reading with a lag of 0.3 s instead of 0.06.  It is
a choice in the settings, normal or steady, and it is written in the same
JSON as py-tuner's, so the two share it.


Testing
-------

There are 83 tests in Kotlin, run on the JVM, and 20 in Python.
The first ones are those of py-tuner, translated: the transform against its
definition and against its inverse; the selection against a sort; the note
names, their reading and the instruments; the detector on the open strings of
the four instruments, on noisy strings, on weak and missing fundamentals, on
a strong second harmonic, on pure tones at four frequencies, at 44.1 and
96 kHz, on silence, on noise and on a note out of range, and its octave
choice; the tuner on strings detuned by known cents against the right note
and string, with another reference A, a locked string, Drop D, offsets, a
capo, a transposition and a noisy room; the stabilizer (a new note after a
pluck and without one, an octave, the wait broken by a gap, the tail of a
note read an octave down, and in the steady response the attack left out
from its first onset, a new string taken at once after it but a fifth from
a ringing string not, and a note from silence that waits); a gliding double
bass string, which the steady response holds to less than half the
movement of the normal one; the noise floor; the strobe, whose bands move
one, two and four stripes a second per cent and stand still on a stiff string
with its inharmonicity; the needle's scales, the spectrum, the texts and the
reference tone. Others check the settings: the values that do not serve, the
JSON written and read back, a `settings.json` of py-tuner read, the editor of
tunings, the Spanish names, and that the licences of the app and of the
documents agree. The tests in Python check the tools of the release
(`tools/zenodo.py`). `tools/test.sh` runs the two kinds at once.

The analysis was also run on the phone, without the window, with the debug
APK, to measure its speed (stage 3); each of the five cases measured gave
the right note within two tenths of a cent.

Without the texts of `LICENSES/` and the documentation, py-tuner for Android
has 61 files of its own (code, layouts, texts, build files, the store texts,
tests and tools) with about 7,970 lines: 3,580 of Kotlin in the app, 1,120
in its tests and 2,140 in the tools.
