How py-tuner for Android was made
=================================

py-tuner for Android is a tuner for guitar, bass, double bass and violin,
with a chromatic mode for any other instrument, on an Android phone.
Nicolas Vaughan made it in November 2026, as the Android version of
py-tuner 0.3.0, his tuner for the desktop (Python, numpy and Qt), made the
same month: the analysis of py-tuner was translated into Kotlin, and the
window was written again for a phone; the current one is 1.5. Here I
explain how it was made, in nine stages.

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
checks every signature with only the public key, releases it on GitHub, puts
it in my F-Droid repository and publishes the source on Zenodo. It was
changed so that the first time it releases the version written in the build,
1.0, instead of the next one. The app has its own Android signing key, kept
out of git. The recipe for F-Droid's own repository is in `fdroid/`, with
the texts and the icon of the store in `fastlane/`.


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


7. Low notes through a phone's microphone
-----------------------------------------

With the app on the phone, the low E of my bass guitar was read badly:
late after the pluck, and lost again while the string still sounded,
where other tuners on the same phone kept it.  The phone was connected to
nothing, so I made the problem again on the computer: a plucked E1, a
little sharp at first, with stiff upper partials that die first, through
the high-pass that a phone's microphone puts under 150 or 200 Hz, and
with white noise 20 dB under the note.  The tuner never chose a wrong
octave on it, but it showed the note only half of the time, and the
first reading came after 0.4 to 0.95 s.

Two stages threw the frames away.  The first was the clarity of the
coarse period.  The microphone leaves the fundamental of a low string
20 or 30 dB down, so the upper partials rule the frame; a stiff string
puts them sharp, which breaks the repetition of the waveform, and they
are the first to sink into the noise.  The clarity was 0.46 to 0.79 in
the attack, under the 0.75 a frame needs, although the period it found
was right.  Low-passed at a few hundred hertz, the same frames gave 0.94
to 0.99.  Now `Detector.analyze` measures the clarity a second time, on
the frame low-passed at twelve times the pitch found (and never under
200 Hz), and keeps the higher of the two; the period, and all that
follows it, still come from the whole band.  The low-pass is a new
`Pitch.lowpass`, applied as the high-pass already was, by its magnitude
in the frequency domain, so without any phase shift.

The second stage was the level gate.  The level of a frame was its RMS
over the whole band, and it had to stand 10 dB over the noise floor
learned from the room; but a low note keeps its sound in a few narrow
partials, and in the whole band its level falls into the noise long
before they do.  Now the level is measured only in the band of the
notes, up to twice the highest note of the range (and never under
500 Hz), both for the note and for the floor.

Before choosing these changes I read how other free tuners treat low
notes: Strobie, Tuner by Michael Moessner, Lingot, aubio, Tartini and
Tuneo.  None of them needs the fundamental, and none asks for clarity
over the whole band: Strobie low-passes what it detects at 5 kHz, and
Lingot analyses only up to about three times its highest note.

The first version of the change, committed here, was then carried to
py-tuner, and there the real guitar recordings of its
`tools/evaluate.py` found it worse than before: taking the period too
from the filtered frame, with the corner at eight times the pitch, gave
a shifted reading 46 cents off and more false notes in the chromatic
mode, and a third rule, that the noise floor should not learn the fading
tail of a note, let the tail of a noisy guitar E through as a false
note.  Both went, here and there, and py-tuner 0.5.0 has the same
analysis as this version.  With what remains, the recordings give what
they gave before; on the synthetic bass, the first reading comes after
0.1 s and the note is shown 92 to 100 % of the time, with the bass's
strings and in the chromatic mode, and the room alone gives no pitch.


8. A tuning fork
----------------

The reference tone lasts three seconds and fades as a string does; to tune
with the hands on the peg, a note that goes on sounding is better.  The
tuning fork came from py-tuner 0.6.0, and the analysis is untouched.  The
`Fork` of `Tone.kt` makes its samples in blocks of 1,024, which a thread
of its own writes to an `AudioTrack` in streaming mode while it sounds.
It keeps its phase from one block to the next, so its note can change
(another string, a semitone, another A or a capo) without a click, and
it rises and falls in 30 ms.  A loop of a fixed length, as the tone uses,
could not do this: a loop of a second holds a whole number of periods,
and on E1 the nearest one is up to 20 cents away.  The sound is almost a
sine, with a second and a third harmonic, at 0.3 and 0.12 of the
fundamental: a phone's loudspeaker gives nothing at 41 Hz, and the ear
takes the low E of a double bass from those harmonics.

The window got a row that shows while the fork sounds, with its note (in
the names of the settings, transposed as the names shown are) and its
octave in two lists, and ♭ and ♯ to move it a semitone.  The words of the
buttons became icons, drawn as vectors with the same strokes as in
py-tuner: a quarter note for the tone, a tuning fork, highlighted while it
sounds, and a gear for the settings, now in the top bar.  The fork stops
when the app is left, as the microphone does.


9. GitHub only
--------------

I stopped using Codeberg for my programs. From 1.4 the source and the
releases of the app are on GitHub alone, and the copy on Codeberg is no
longer kept up to date. The release script lost its Codeberg steps, which
made a second release there with `tea`, and the README, the About dialog,
the documents and the credits name GitHub only. My F-Droid repository did
not move: it was still served from Codeberg's pages, and each release went
on putting its APK there. At the end of December 2026 it moved to GitHub
Pages as well, to `https://nicolasvaughan.org/fdroid/repo`, with the same
key; whoever had the old address has to add the new one.


10. A steadier reading
----------------------

I was still not satisfied with how steady the reading was, on the phone
and on the computer, so the analysis changed in py-tuner first and then
here, line for line. On the real guitar recordings that py-tuner is
measured with, the fundamental of a string wandered 4 cents either way
from frame to frame, while its fourth and fifth partials held within less
than one: the two planes of vibration of a real string beat, and the
fundamental most. The fit weighted each partial by its loudness only, so
the fundamental ruled it; and in one frame the pitch and the inharmonicity
B traded off, a frame that read B high reading the note low.

`StringModel`, in `Pitch.kt`, now learns the string sounding over its
frames. It averages B, and once four frames have told it, each frame takes
its first partial from all its partials with B held there; it also learns
how much each partial wanders around its own mean, and weighs it by
V/(V + that variance), with V one cent squared. A partial without history
gets the lowest trust of the others, and another note starts everything
over. On py-tuner's recordings the reading moves 40 % less from one frame
to the next, and the false notes are as before; on a synthetic string
whose fundamental wavers 4 cents, each frame comes within 0.2 cents of
the truth instead of 1.9.

Then, trying it on the phone, I found that a note fading out was dropped
while I could still hear it. The fixed level of -60 dBFS cut it, and under
it the 10 dB a sound had to stand over the room's learned noise. On a
string fading in a quiet room, with the hiss at -70 dBFS, the reading
stopped at -60 dB; with the fixed level at -80 dBFS it went on to -68 dB
with a margin of 10 dB, -72 with 6, and -76 with none, and the room alone
gave no pitch with any of them. The fixed level is now -80 dBFS and the
margin 6 dB, which became a setting, "Over the noise (dB)", as in
py-tuner. The settings store every value, so a lower default would not
have reached the phones that had the app; settings that have no margin
yet and still hold the -60 that came with them take the new level. A
pluck, which lets a new note in sooner, must now pass the same gate as
the analysis, so that a bump of the room's noise is not one.


Testing
-------

There are 98 tests in Kotlin, run on the JVM, and 28 in Python. The first
ones are those of py-tuner, translated: the transform against its definition
and against its inverse; the selection against a sort; the note names, their
reading and the instruments; the detector on the open strings of the four
instruments, on noisy strings, on weak and missing fundamentals, on a strong
second harmonic, on pure tones at four frequencies, at 44.1 and 96 kHz, on
silence, on noise and on a note out of range, and its octave choice; the
tuner on strings detuned by known cents against the right note and string,
with another reference A, a locked string, Drop D, offsets, a capo, a
transposition and a noisy room; the stabilizer (a new note after a pluck and
without one, an octave, the wait broken by a gap, the tail of a note read an
octave down, and in the steady response the attack left out from its first
onset, a new string taken at once after it but a fifth from a ringing string
not, and a note from silence that waits); a gliding double bass string,
which the steady response holds to less than half the movement of the normal
one; a bass's low E through a phone's microphone, read within 0.2 s of the
pluck and shown most of the time while it fades, and the room alone without
a pitch; a string whose fundamental wavers, read from its steady partials,
and the model of the string; a fading string read under the old level of -60
dBFS, the margin over the noise, and old settings taking the new level; the
low-pass; the noise floor; the strobe, whose bands move one, two and four
stripes a second per cent and stand still on a stiff string with its
inharmonicity; the needle's scales, the spectrum, the texts and the
reference tone; and the tuning fork (its pitch on E1, a change of note
without a click, its fades, and its note written as the names shown are).
Others check the settings: the values that do not serve, the JSON written
and read back, a `settings.json` of py-tuner read, the editor of tunings,
the Spanish names, and that the licences of the app and of the documents
agree. The tests in Python check the tools of the release
(`tools/zenodo.py`). `tools/test.sh` runs the two kinds at once.

The analysis was also run on the phone, without the window, with the debug
APK, to measure its speed (stage 3); each of the five cases measured gave
the right note within two tenths of a cent.

Without the texts of `LICENSES/` and the documentation, py-tuner for Android
has 65 files of its own (code, layouts, texts, build files, the store texts,
tests and tools) with about 8,830 lines: 3,990 of Kotlin in the app, 1,360
in its tests and 2,240 in the tools.
