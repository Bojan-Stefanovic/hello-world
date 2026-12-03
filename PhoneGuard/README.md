# PhoneGuard

Lokalni Android skener za malware / stalkerware / špijunske aplikacije i monitor kamere i mikrofona.
Bez root-a, **bez INTERNET dozvole**, ništa ne briše automatski.

## Struktura

```
app/src/main/java/com/phoneguard/
├── PhoneGuardApp.kt, MainActivity.kt
├── data/      Room baza (AppResult, SensorEvent), Prefs, ScanRepository
├── ioc/       IocDatabase – parser Echap ioc.yaml + uvoz iz fajla (SAF)
├── scanner/   AppScanner (izvor, skrivena ikona, dozvole, posebni pristupi, sertifikat), NetworkUsage
├── risk/      RiskRules – SVA pravila i težine na jednom mestu
├── system/    SystemChecks – VPN, korisnički CA, programerske opcije, ADB, nepoznati izvori, root, zaključavanje
├── monitor/   SensorMonitorService (FGS specialUse), DeviceContext, BootReceiver
├── export/    ReportExporter – JSON/TXT + deljenje
└── ui/        Compose ekrani: Početna, Aplikacije, Detalji, Sistem, Monitor, Vodič za dozvole
app/src/main/assets/ioc.yaml   inicijalni snimak AssoEchap/stalkerware-indicators (CC BY 4.0)
```

## Build

```
./gradlew assembleDebug        # -> app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # testovi IOC parsera i pravila rizika
```

## Instalacija (sideload)

1. Prebacite `app-debug.apk` na telefon (USB, Drive…) ili: `adb install app-debug.apk`.
2. Otvorite APK na telefonu → dozvolite „Instaliraj nepoznate aplikacije" za aplikaciju iz koje ga otvarate
   (fajl menadžer/Chrome). **Posle instalacije tu dozvolu ponovo isključite.**
3. Play Protect može upozoriti na „nepoznatu aplikaciju" – izaberite *Više detalja → Ipak instaliraj*.

## Dozvole (posle prvog pokretanja)

U aplikaciji: meni ⋮ → **Vodič za dozvole** (vodi na tačne ekrane).

| Dozvola | Zašto | Gde |
|---|---|---|
| Pristup podacima o korišćenju | pozadinski saobraćaj po aplikaciji (7 dana) + koja je aplikacija bila u prvom planu kad se uključila kamera/mikrofon | Podešavanja → Aplikacije → Specijalan pristup → Pristup podacima o korišćenju → PhoneGuard |
| Obaveštenja | upozorenja Monitora + stalno obaveštenje servisa | traži se pri uključivanju Monitora |
| Optimizacija baterije (preporučeno) | da sistem ne ugasi Monitor | Podešavanja → Baterija → PhoneGuard → Bez ograničenja |

**Android 13+:** ako je prekidač za „Pristup podacima o korišćenju" siv („Ograničeno podešavanje"):
Podešavanja → Aplikacije → PhoneGuard → ⋮ (gore desno) → **Dozvoli ograničena podešavanja**, pa ponovo.

## Korišćenje

1. **Početna → Skeniraj.** Kartica „Šta je pronađeno" prikazuje sumnjive aplikacije (sa glavnim razlogom),
   probleme sistema i sumnjive događaje kamere/mikrofona.
2. Dodirnite aplikaciju → vidite sve razloge za skor, posebne pristupe sa dugmićima „Otvori"
   (da ih isključite), **Podešavanja** i **Deinstaliraj** (sistemski dijalog).
   Admin aplikacije prvo isključite u Bezbednost → Aplikacije administratora uređaja.
3. **Monitor** → uključite praćenje. Upozorenje stiže ako se kamera/mikrofon uključe dok je ekran ugašen,
   telefon zaključan ili je u prvom planu početni ekran.
4. **Nova IOC baza:** preuzmite `ioc.yaml` sa github.com/AssoEchap/stalkerware-indicators na drugom uređaju
   ili browserom, pa Početna → *Učitaj iz fajla*. Zatim ponovo skenirajte.
5. **Izveštaj:** meni ⋮ → Izvezi TXT/JSON (deljenje ide samo tamo gde vi izaberete).

## Podešavanje pravila

Sve težine, pragovi (Sumnjivo ≥ 50, Za proveru ≥ 20) i lista poznatih izdavača su u
`risk/RiskRules.kt`. IOC poklapanje uvek daje „Poznata pretnja" (100).

## Ograničenja

- Bez root-a Android ne otkriva *koja* aplikacija koristi mikrofon, samo da se koristi; zato se beleži
  aplikacija u prvom planu i stanje ekrana.
- „Skrivena ikona" kod sistemskih aplikacija je normalna i ne boduje se.
- Visok skor ≠ dokaz. Proverite razloge; legitimne aplikacije (npr. menadžeri lozinki, tastature,
  aplikacije za pametni sat) mogu imati iste pristupe.
