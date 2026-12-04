# AOD Vreme 2.2

Zamena za Samsungov Always On Display sa podesivim izgledom: sat, datum, temperatura i vreme
(Open-Meteo, bez API ključa), ikonice obaveštenja, baterija.

Build: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`

## Ponašanje (po uzoru na Samsung AOD)
| Radnja | Šta se desi |
|---|---|
| Jedan dodir | pojačava osvetljenje na X s (u režimu „Dodirni za prikaz" prikazuje sadržaj) |
| Podizanje telefona | isto kao dodir (akcelerometar) |
| Dvostruki dodir | zaključani ekran / PIN-šablon odmah / ništa (podesivo) |
| Dodir na zonu otiska | AOD odmah nestaje, ispod je zaključani ekran sa aktivnim senzorom |
| Power dugme | zaključani ekran (kao Samsung) ili potpuno gašenje |
| U džepu (senzor blizine) | prikaz se gasi |
| Režim Auto, u mraku | ekran odmah crn, gasi se po isteku ekrana; vraća se kad se upali svetlo |
| Svetlo u prostoriji | automatska osnovna osvetljenost |

## Podešavanja izgleda
Font (11 sistemskih + sopstveni TTF/OTF), sat vodoravno ili uspravno, veličina sata i teksta,
pozicija (prevlačenjem u pregledu ili klizačima), boje, šta se prikazuje, zaštita od burn-in-a.

## Ograničenje
Aplikacija ne može da uključi Samsungov senzor otiska dok je sama prikazana (to može samo sistemski AOD).
Zato zona otiska sklanja AOD čim je dodirnete; ako otisak ne prođe iz prvog puta, podignite i ponovo prislonite prst.

## Animacija punjenja
Originalni pixel-art borac (tamnoplavi kimono, crveni pojas, beli zavoji) pojavljuje se na AOD-u dok je punjač priključen.
Faze po procentu: 0–30 bela energija, 30–50 zlatna, 50–70 zlatna sa munjama, 70–90 plamena, 90–99 plava,
100 srebrna levitacija. Pri otkačinjanju se teleportuje i nestaje. Kod: `Fighter.kt` (crtanje), `ChargeDirector.kt` (tok).
Pregled svih sličica: `./gradlew testDebugUnitTest` → `app/build/fighter-preview.png`.
