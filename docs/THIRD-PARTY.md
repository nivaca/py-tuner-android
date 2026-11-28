Open-source software used by py-tuner for Android
=================================================

*(Español: [TERCEROS_es.md](TERCEROS_es.md))*

py-tuner for Android is free software, under the GNU General Public License,
version 3 or later (GPL-3.0-or-later). Its code is a translation into Kotlin
of py-tuner 0.3.0, by the same author and under the same licence. This page
lists what the APK carries from others, the free tuners whose ideas py-tuner
took (and so this app), and the tools that build, test and publish it.
Licences are given as SPDX identifiers, as each project declares them.


What the APK carries
--------------------

| Software | Version | Licence | Copyright | What it is for |
|---|---|---|---|---|
| [Kotlin standard library](https://kotlinlang.org) | 2.2.10 | Apache-2.0 | © JetBrains s.r.o. and Kotlin contributors | The language of the app |

The Apache License 2.0 allows its use in a program under the GPL 3. Its full
text, and that of the GPL, are in [`LICENSES/`](../LICENSES) and in the app
(menu > Licences). Everything else the app uses (the microphone, the sound
output, the window, the JSON of the settings) is part of Android.


What it learnt from other programs
----------------------------------

The analysis is py-tuner's. py-tuner took these ideas from other free
tuners, whose sources were read, and wrote them again in Python; this app
translates py-tuner's Python into Kotlin. No code of these programs is in
py-tuner or in this app.

| Software | Licence | What py-tuner, and so this app, owes it |
|---|---|---|
| [FMIT](https://github.com/gillesdegottex/fmit) (Free Music Instrument Tuner), by Gilles Degottex | GPL-2.0-or-later (its libraries LGPL-2.1-or-later) | The shape of a tuner's analysis: a coarse estimate that cannot be wrong by an octave, then a fine one; and the study of where its precision is lost |
| [Strobie](https://github.com/dsego/strobe-tuner) (strobe-tuner), by Davorin Šego | GPL-3.0 | The strobe driven by the phase of each partial, its rate scaled to cents and its stripes fading with the noise, and its vernier and harmonic modes; the prominence of a partial over its local background (its harmonic stack); the high-pass under the range; onsets as a level 1.5 times its envelope; a new note that is a harmonic or an undertone of the one sounding waits longer; the note held until 10 cents past halfway; note offsets; the trace of the deviation; the noise floor learned from the room, and the spectrum with its loudest peaks named; detection under a low-pass, which this app (from version 1.2, and then py-tuner 0.5.0) applies when it judges the clarity of a low note |
| [Entropy Piano Tuner](https://gitlab.com/tp3/Entropy-Piano-Tuner), by Haye Hinrichsen and Christoph Wick | GPL-3.0 | Its stroboscope, which demodulates the sound at each target partial with a decaying average; the negative weights of its key recognizer's kernel, where the partials of a wrong octave would fall |
| [Tuneo](https://github.com/DonBraulio/tuneo), by Braulio Ríos | "MIT No-Competition" (MIT with a restriction on commercial app stores) | Following the note that is sounding while it decays, and a full search again after a pluck; the scrolling history of the deviation; the needle's fine scale, an arctangent, as its gauge. Its licence adds a restriction that the GPL does not allow, so nothing of it is in py-tuner or in this app: only its ideas |
| [pianito](https://github.com/4esv/pianito), by Axel Stevens | MIT | A search clamped near the strings when they are known; synthetic test tones with an attack, decaying partials and a weak fundamental (the tests here use them); the reference tone |
| [Lingot](https://github.com/ibancg/lingot), by Iban Cereijo and Jairo Chapela | GPL-2.0-or-later | A level analysed only in the band of the notes (Lingot works only up to about three times its highest frequency): this app, from version 1.2, and then py-tuner 0.5.0, measure the level of the gate there |

The methods come from the literature: McLeod and Wyvill's normalized square
difference function ("A smarter way to find pitch", 2005), and the
inharmonicity of stiff strings, f_n = n·f0·√(1+B·n²) (Fletcher, 1964).

The tools of the release (`tools/release.py`, `tools/zenodo.py`,
`tools/store_notes.py`, `tools/check_reproducible.py`) and the build's
signing step were taken from Slowdown, the author's Android version of
py-slowdown, under the same licence.


Tools that build and test it
----------------------------

| Software | Licence | What for |
|---|---|---|
| [Gradle](https://gradle.org) and its wrapper (`gradle/wrapper/`, in the source) | Apache-2.0 | Builds the app |
| [Android Gradle Plugin](https://developer.android.com/build) and the Android SDK (build-tools, platform 36) | Apache-2.0 (the SDK under the Android Software Development Kit License) | Builds, shrinks (R8), signs and checks the APK |
| [Kotlin compiler](https://kotlinlang.org) | Apache-2.0 | Compiles the app |
| [JUnit](https://junit.org/junit4/) 4.13.2 | EPL-1.0 | The tests of the Kotlin code |
| [JSON-java](https://github.com/stleary/JSON-java) (org.json) 20250517 | Public Domain | The JSON of the settings in the tests on the JVM (on Android, the system has its own) |
| [Python](https://www.python.org) | PSF-2.0 | The tools of the release and their tests |
| [GnuPG](https://gnupg.org) | GPL-3.0-or-later | Signs the APK, `SHA256SUMS` and the tag |
| [gh](https://cli.github.com) and [tea](https://gitea.com/gitea/tea) | MIT | Make the releases on GitHub and Codeberg |
| [fdroidserver](https://gitlab.com/fdroid/fdroidserver) | AGPL-3.0-or-later | Makes the own F-Droid repository |
| [Inkscape](https://inkscape.org) | GPL-2.0-or-later | Draws the icon of the stores from its SVG |
