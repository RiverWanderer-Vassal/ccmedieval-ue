# Film music: sources and licences

The battle films' music is made by `tools/make_film_music.py` from tunes of the Middle Ages, played on real recorded
instruments (core film standard: period tunes in the public domain, real-instrument samples, never chiptune).

`python3 -I tools/make_film_music.py <VSCO-2-CE folder> art` writes `art/film_intro_lhomme_arme.wav`,
`art/film_intro_dies_irae.wav`, `art/film_intro_ce_fut_en_mai.wav`, `art/film_end.wav` and `art/film_call.wav` (the
trumpet call heard with a film's "A lucky roll!" callout); `tools/package.sh` puts
them in the module's `sounds/`. Copies are kept in iCloud `CCUE/CCM/src/film-music/` and the project's
`ccm/film-music/`, so a build needs no download.

## The instruments

VS Chamber Orchestra Community Edition (VSCO-2 CE), by Sam Gossner and Simon Dalzell: https://github.com/sgossner/VSCO-2-CE,
released under CC0 1.0 (no rights reserved). Used: Brass/OldTrombone/Sustain (sackbuts), Brass/Trumpet/sus,
Woodwinds/Oboe/Sus (shawms), Woodwinds/Bassoon/sus (bombarde), Woodwinds/Flute/susNV (recorder), Strings/Solo
Violin/Arco Vib (fiddle), Strings/Cello Section/susvib and Viola Section/susvib (drones), Strings/Harp, Percussion/Timpani
(nakers), VSCO 1 Percussion tenor drum (tabor) and large hand drum, Percussion/Tamb1-Hit, Fing_Cymb.

## The tunes

The melodies are medieval and long out of copyright. The notes were taken from the transcriptions in these English
Wikipedia articles (fetched 29 Dec 2026), re-entered note by note as plain pitch and length lists; no Wikipedia text,
markup or engraving is used. The articles name no manuscript beside their scores.

| Piece | Tune | Date | Article (revision) |
|---|---|---|---|
| `lhomme_arme` | L'homme armé, Burgundian song | 15th century | "L'homme armé" (1364375567) |
| `dies_irae` | Dies irae, Gregorian sequence, Dorian mode | 13th century | "Dies irae" (1393198125) |
| `ce_fut_en_mai` | Ce fut en mai, Moniot d'Arras | 13th century | "Ce fut en mai" (1351312789) |
| `end` | the last cadence of L'homme armé | 15th century | as above |
| `call` | a heraldic call on L'homme armé's opening leap (G-G-C-G-D) | 15th century | as above |

Notes against the transcriptions: L'homme armé's second phrase ("doibt on doubter") is taken at the upper D (D5), as the
song is sung, where the article's relative-octave markup reads an octave higher; its last strain ends as written.
Dies irae is played in organum (the tune with its fifth below), as chant was sung from the 9th to the 12th century.

Which film gets which: the opening plays L'homme armé for battles from 1300 on and Dies irae for earlier ones; the
battlefield tour and the turns told in brief play Ce fut en mai; the end plays the cadence. `-Dmusic=none` turns it off.

Each pitch was checked after rendering (every note of every part against its intended pitch, `f0` on the samples).
