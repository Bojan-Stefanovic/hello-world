# AOD Vreme

Zamena za Always On Display: kad se ekran ugasi, prikazuje crn ekran sa satom, datumom,
a ispod **temperaturu i vreme** (Open-Meteo, bez API ključa). Pravljeno za Samsung (One UI).

Build: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`

Posle instalacije u aplikaciji: dozvolite *Prikaz preko drugih aplikacija*, *Bez ograničenja baterije*,
izaberite grad (ili „Koristi moju lokaciju"), uključite prekidač. Isključite Samsungov AOD.

- Dodir → otključavanje; power dugme dok je sat prikazan → ekran se gasi skroz do sledećeg paljenja.
- Ne prikazuje se tokom poziva; opciono gašenje posle X min i ispod X% baterije.
- Sadržaj se pomera svakog minuta (zaštita od burn-in-a), osvetljenost podesiva (podrazumevano 5%).
