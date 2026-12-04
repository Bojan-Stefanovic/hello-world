# AOD Vreme 2.3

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
Lik iz gotovih sprite-ova pojavljuje se na AOD-u dok je punjač priključen.
Faze po procentu: 0–30 bela energija, 30–50 zlatna, 50–70 zlatna sa munjama, 70–90 duga kosa, 90–99 plava,
100 srebrna. Pri svakom pragu se vidi prelaz (bljesak); ako se punjač priključi na višem procentu, lik prolazi
kroz sve forme redom. Pri otkačinjanju se smiri, teleportuje i nestaje.
Kod: `ChargeDirector.kt` (tok), `Sprites.kt` i `ChargeAnimation.kt` (crtanje).
Sličice: `app/src/main/assets/fighter/` (256×260, providna pozadina, poravnate po stopalima).
Sličice nisu u repozitorijumu (tuđi lik, samo za ličnu upotrebu). Prave se iz 4 lista sprite-ova:
`python3 tools/slice_sprites.py list1.jpg list2.jpg list3.jpg list4.jpg app/src/main/assets/fighter`.
Bez njih aplikacija radi, samo se lik ne prikazuje.
