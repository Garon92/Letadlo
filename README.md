# ✈ Letadlo.app

Jednoduchý letecký simulátor pro Android, který se ovládá **jen náklonem telefonu**.
Vyber si jeden ze sedmi strojů, leť volně nebo plň jeho úkoly a sbírej body. Když se vybouráš, let skončí.

## Stažení

Nejnovější APK je vždy tady: **[Letadlo.apk](https://github.com/Garon92/Letadlo/releases/latest/download/Letadlo.apk)**
(sestavuje se automaticky přes GitHub Actions z větve `main`).

Na telefonu povol instalaci z neznámých zdrojů a APK otevři. Vyžaduje Android 8.0+ a OpenGL ES 3.0.

## Co je nového ve verzi 1.2

- Všech sedm strojů má nové 3D modely, stejné jako v náhledech v menu. Při rozjezdu se kamera
  přesune ze šikmého záběru za ocas. U dopravního letadla, stíhačky a bombardéru se po vzletu zasune podvozek.
- V šesti kabinách fungují přístroje. Vlevo čteš rychlost v km/h, vpravo nadmořskou výšku v metrech.
  Vzducholoď má uprostřed kormidlo a ukazatel páry, dron má vlastní FPV kameru.
- **Za letu** táhni prstem přes scénu a rozhlédni se kolem stroje. Po puštění se vnější kamera sama vrátí.
  **V pauze** klepni na **Volná kamera**. Let zůstane zastavený, ovládací prvky zmizí a pohled si upravíš
  tažením a přiblížením dvěma prsty. Klepnutím nebo tlačítkem Zpět se vrátíš do pauzy.
- Přibyly prostorové stíny, odlesky kabin a vody, zasněžené horské svahy, pojezdové cesty, větrný rukáv,
  detailnější lesy a vesnice. Ve městě uvidíš panorama už z dráhy. Na minimapě najdeš ulice, parky i řeku.

## Jak se hraje

1. V menu vyber **letadlo** dole v řadě, šipkami nebo přejetím přes velký náhled.
   Vedle názvu vidíš přibližnou cestovní rychlost, pod ním úkol. Vpravo vyber **mapu**
   (Hory, Město nebo Krajina) a klepni na **Vzlétnout**. Hra si obě volby zapamatuje.
2. Drž telefon na šířku v pohodlné poloze – během odpočtu **3, 2, 1, LEŤ!** se tahle poloha (sklon i náklon do strany)
   uloží jako „rovný let", takže letadlo samo nezatáčí, ani když telefon držíš trochu nakřivo.
   Jakmile je poloha uložená, ťuknutím odpočet přeskočíš. Při úplně prvním letu se nejdřív ukáže krátký návod
   a karta s úkolem letadla; kdykoli je najdeš i pod **?** v menu.
3. Letadlo se samo rozjede po dráze. Žlutý proužek pod rychlostí ukazuje, kolik ještě chybí do vzletu.
   Až se objeví žluté *„Teď!“*, nakloň horní hranu telefonu k sobě a vzlétneš. Při obrácené výškovce ji nakloň od sebe.
   Vrtulník nejdřív roztočí rotor a pak vzlétá svisle.
4. Natáčení telefonu jako volantem (nebo náklon do strany) = zatáčka.
   Horní hrana k sobě = stoupání, od sebe = klesání.
   **Akrobacie:** když telefon nakloníš za plnou výchylku, letadlo se začne volně točit –
   do strany výkrut, k sobě looping (od sebe looping dolů). Čím víc za hranu, tím rychleji.
   Po povolení se samo srovná; z půl loopingu vznikne obrat o 180°. Stíhačka a dron jsou nejobratnější,
   dopravní letadlo a bombardér to zvládnou jen pomalu, vrtulník a vzducholoď vůbec.
5. **Dvojím ťuknutím** na obrazovku telefon kdykoli znovu zkalibruješ (palce, které jen leží na okraji
   displeje, nic nespustí ani nezablokují). Náklon do strany se měří jako natočení volantu, takže zatáčí
   stejně, ať je telefon zakloněný jakkoli.
6. Kulatá tlačítka vpravo dole: klepnutí na **kameru** přepíná pohled zvenku a z kabiny, **podržení**
   zapne **🎬 filmový průlet** (kamera počká před letadlem a nechá ho prosvištět kolem);
   **ikona počasí** přepíná den, západ slunce, noc a **déšť** (v horách **sníh**) se zataženou oblohou
   a kratším dohledem.
   Když cíl není vidět, ukazuje k němu **šipka kolem středu obrazovky**.
   Vpravo nahoře je průhledná mapa okolí natočená ve směru letu (ťuknutím se přiblíží na 1,5 km a zase oddálí na 3 km),
   vedle ní tlačítko **⏸ pauza** – nahoře, kam při držení telefonu nedosáhnou palce.
   Pauza se zapne i tlačítkem zpět a sama, když odejdeš z aplikace (hovor, oznámení); po návratu je zase odpočet.
   V pauze jde let **dokončit do menu** (skóre i rekord se uloží) nebo začít **znovu** – rozehraný let
   se ukončí až druhým ťuknutím, ať o něj nepřijdeš omylem –
   a dá se tam doladit **citlivost** i **obrácená výškovka** bez odchodu z letu.
   Tlačítka hlasitosti ovládají zvuk hry; tlačítka na konci letu reagují až po chvilce, ať je omylem nezmáčkneš.
7. **Sportovní letadlo** má vlevo tlačítko kouře (zapnuté svítí) – za křídly a ocasem táhne červenou, bílou
   a modrou stopu, takže je na obloze vidět každý looping a výkrut.
   **Stíhačka** má vlevo tlačítko 🚀 – dokud ho držíš, neomezeně pálí rakety přesně do zeleného zaměřovače.
   **Bombardér** má tlačítko 💣 – shazuje silné bomby, zelený kruh na zemi ukazuje, kam dopadnou.
   **Vzducholoď** má dělo (koule letí po oblouku do měděného zaměřovače) a tlačítko páry –
   dokud ho držíš, pluje rychleji a píská parní píšťala; páru doplňují sebraná ozubená kola.
   Výbuchy rozházejí auta a lidi, zbortí budovy a domy, spálí stromy a zanechají ohořelou zem a hořící trosky.
8. Náraz do země, hory, budovy, stromů, elektrárny nebo pád do vody let ukončí.
   Když míříš do terénu, zabliká **⚠ VYTÁHNI!** a ozve se varovné pípání.
   Měkké dosednutí na dráhu je přistání – můžeš zase vzlétnout. Vrtulník přistane na jakékoli rovině i na střeše,
   ale jen pomalu a zpříma (do ~90 km/h); nad střechou se dá zpomalit stejně jako nad zemí.
9. Tečka v umělém horizontu vlevo dole ukazuje, jak je telefon nakloněný: kruh = plná výchylka,
   oranžová = akrobacie (výkrut, looping).
   Úspěchy (kruh, zásah, přistání, záchrana) doprovodí krátký zvuk a jemné zavibrování.
   Když proletíš mrakem, všechno kolem zbělá. Při ostrém manévru se z konců křídel táhne **kondenzovaná pára**,
   stíhačka nad 1 225 km/h **prorazí zvukovou bariéru** (třesk, kužel páry, ukazatel Machova čísla).
10. Na obloze létají **cizí letadla** – dopravní vysoko, sportovní a vrtulníky nízko, občas stíhačka;
    v noci a v dešti blikají zábleskovými světly na koncích křídel (stejně jako vlastní letadlo).
    Proudová letadla a bombardér nechávají ve velké výšce **kondenzační čáry**, stíhačka má **forsáž**.
    Těsný průlet zasviští, kombo ×4 a ×8 ohlásí fanfára a zlaté skóre.
    Těsný průlet kolem nich dá body, srážka let ukončí. V minimapě jsou jako malé bílé tečky.
11. U obou konců dráhy svítí **PAPI** – čtyři světla sestupu: 2 bílá a 2 červená = správně, víc červených = moc nízko.
    Ukážou se, když letíš k dráze; brány přistávacího koridoru dopravního letadla leží přesně na téhle ose.

Pod **ozubeným kolečkem** najdeš posuvník **citlivosti náklonu** (ve výchozím nastavení plná zatáčka už při ~15° náklonu telefonu),
volbu **Obrátit výškovku** a vypínače **Zvuku** a **Vibrací**.

## Hratelnost

Každý let sbírá **skóre** a **kombo** (násobitel až ×8, drží se, dokud plníš cíle):

- **Nízký let** – body přibývají podle rychlosti a toho, jak blízko země letíš.
- **Těsně!** – bonus za průlet těsně kolem budovy, stromu nebo elektrárny.
- **Přistání** – hodnocení ★–★★★ podle toho, jak měkce dosedneš na dráhu. Další přistání se počítá,
  až když mezitím letíš aspoň 15 s a vystoupáš nad 30 m (poskakováním po dráze se body nesbírají).
- **Akrobacie** – looping a výkrut; opakovaný manévr v krátké době dává čím dál méně bodů
  a ve výšce kombo neprodlužuje (nízko nad zemí ano – tam je to riskantní).

A každé letadlo má vlastní úkol (zářící značky ukazují cíle přes celou obrazovku i v mapě):

| Letadlo | Úkol |
| --- | --- |
| 🛩️ Sportovní | zlaté kruhy nízko nad krajinou, mezi stromy a domy (modře je vidět i další kruh) |
| ⚡ Stíhačka | kruhy v horských údolích a ulicích mezi mrakodrapy, terčové balony a pozemní cíle pro rakety |
| 💣 Bombardér | továrny, sklady paliva a radary; tlačítko pohledu má navíc **🎯 pohled dolů** |
| 🚁 Vrtulník | záchrana zraněných ze střech mrakodrapů, horských svahů a luk → přistát u nemocnice na letišti; u cíle sám přibrzdí a stačí nad ním chvíli viset – **naviják** zraněného vytáhne (a u nemocnice spustí) |
| ✈️ Dopravní | trasa přes 4 body, přistávací koridor a hodnocené přistání; pak zastaví a letí znovu |
| ⚙️ Vzducholoď | řetězy zlatých ozubených kol (doplňují páru), pirátské vzducholodě sestřelované dělem po oblouku |
| 🎥 FPV dron | závod neonovými branami nízko v ulicích, mezi stromy a v údolích; úseky po 10 branách na čas (s **rekordem úseku** pro každou mapu), salta za body |

Do menu se vrátíš přes **⏸ pauzu** (nebo tlačítkem zpět). V menu je u každé mapy rekord pro vybrané letadlo
a **medaile** 🥉🥈🥇 – každé letadlo má vlastní hranice (dopravní let trvá minuty, dron sbírá body po vteřinách).
Po letu je vidět i nejvyšší rychlost, nejvyšší kombo a kolik bodů chybí do další medaile.
Pod **pohárem** v menu jsou **statistiky** (počet letů, čas ve vzduchu, kilometry, kruhy, záchrany…) a **13 úspěchů**
– od prvního vzletu přes zvukovou bariéru a přistání za ★★★ po let se všemi sedmi stroji.
Při prvním letu s každým letadlem se ukáže krátká karta s jeho ovládáním.

## Letadla

| Letadlo | Vlastnosti |
| --- | --- |
| 🛩️ Sportovní | ~300 km/h, krátký rozjezd, klidné a snadné |
| ⚡ Stíhačka | ~2 200 km/h, ostré zatáčky, rakety a zaměřovač |
| ✈️ Dopravní | ~840 km/h, dlouhý rozjezd, pomalé zatáčky |
| 🚁 Vrtulník | ~270 km/h, svislý vzlet, přistání kdekoli, náklon k sobě = stoupání |
| 💣 Bombardér | ~480 km/h, čtyři vrtule, neomezené bomby |
| 🎥 FPV dron | ~150 km/h (střemhlav ~210 km/h), otočka o 90° za necelou vteřinu, výchozí pohled z FPV kamery, tlačítko salta |
| ⚙️ Vzducholoď | ~125 km/h (s párou ~210 km/h), steampunk: plátěný balon, dřevěná gondola, mosazná děla, svislý vzlet, přistání kdekoli |

## Mapy

| Mapa | Co v ní je |
| --- | --- |
| 🏔️ Hory | Dlouhé údolí od letiště, štíty přes 1 800 m se sněhem, jehličnaté lesy, balvany, ovce |
| 🏙️ Město | Mrakodrapy, ulice s auty a chodci, předměstí, parky a řeka s loďkami |
| 🌾 Krajina | Pole, lesy, vesnice s kostelem, jezera s plachetnicemi, krávy, větrné elektrárny |

Všude létají hejna ptáků a plují mraky. Při západu slunce je nebe oranžové a začínají se rozsvěcet okna,
v noci svítí okna, pouliční lampy, světla dráhy, světla aut i přistávací světlo letadla.
Svět je procedurálně generovaný a nekonečný.

Výbuch letadla rozhází auta a lidi v okolí.

## Technicky

- Kotlin + OpenGL ES 3.0, bez herního enginu a bez závislostí (jen Android SDK).
- Terén se generuje po čtvercích 640 × 640 m na pozadí, se dvěma úrovněmi detailu.
- Kolize používají přesně stejnou triangulaci jako vykreslený terén.
- **Adaptivní kvalita:** když obraz dlouhodobě nestíhá, zkrátí se dohled a ubude detailů (v nejhorším
  případě i rozlišení); na displejích 90/120 Hz se kreslí 60 snímků za sekundu, ať telefon zbytečně nehřeje.
- Modely se nahrávají do GPU jednou pro každý typ letadla. Jemná mapa stínu stroje se obnovuje každý snímek,
  okolní krajina má vlastní mapu, která se přepočítá při posunu kamery, změně světla nebo načtení krajiny.
- Hledání míst pro cíle i zásahy střel se ptají jen na už spočítané okolí
  (dřív to občas zaseklo obraz); vlastní letadlo se kreslí v souřadnicích kolem kamery, aby se ani stovky
  kilometrů od letiště netřáslo.
- Letový model je arkádový: náklon telefonu → cílový náklon křídel a sklon nosu, motor táhne pořád.

```
app/src/main/java/app/letadlo/
├── MainActivity.kt      výběr letadla a mapy, spuštění letu
├── MenuDialog.kt        nastavení, přehled úspěchů a nápověda
├── GameActivity.kt      hra, HUD, obrazovka havárie
├── FreeCameraView.kt    ovládání kamery v pauze
├── TiltInput.kt         čtení náklonu (gravitační senzor) a kalibrace
├── game/                čistá logika bez Androidu (testovatelná na JVM)
│   ├── World.kt         terén, mapy, stromy, budovy, kolize
│   ├── AircraftMeshes.kt, CockpitMeshes.kt   modely strojů a přístroje
│   ├── ChaseCamera.kt    kompozice pohledu a otáčení kolem stroje
│   ├── FlightModel.kt   letový model
│   └── ...
└── gl/                  vykreslování (shadery, chunky, renderer)
```

### Sestavení

```bash
./gradlew testDebugUnitTest assembleRelease
```

Výsledek: `app/build/outputs/apk/release/app-release.apk`. Podpisový klíč `app/letadlo.keystore`
je záměrně veřejný (jen pro sideload), aby šly nové verze instalovat přes staré.
