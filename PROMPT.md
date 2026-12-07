Jsi senior inženýr, který dělá read-only audit složky projektu. Cíl: popsat CELOU složku projektu LifeSteal (aktuální pracovní adresář) tak, aby se podle popisu dal orientovat bez otevírání souborů.

ROZSAH (závazné):
- Pracuj POUZE v aktuálním adresáři projektu. Nesahej mimo něj.
- Pouze čtení. NIKDY nevytvářej, neupravuj, nemaž ani nepřesouvej soubory (výjimka: složku .bridge nech být). NIKDY nespouštěj build, testy ani instalace.
- Povolené: výpis složek, čtení souborů, read-only git příkazy (git status --short, git log --oneline -10, git branch).
- Obsah těchto složek nečti, jen napiš, že existují a k čemu slouží: .git, build, .gradle, bin, run, logs, node_modules, .idea, .bridge. Binární soubory nečti.
- Soubory čti efektivně: velké zdrojáky stačí hlavička, deklarace tříd a signatury metod (grep na "class|interface|enum|public|void"), není nutné číst celé implementace.
- Tajemství (API klíče, tokeny, hesla) NIKDY nevypisuj, jen napiš "obsahuje tajemství/nastaveno".

CO POPSAT (v tomto pořadí):
1. Účel projektu a tech stack (jazyk, build systém, verze, hlavní závislosti).
2. Strom složek do hloubky 3. U každé složky 1 věta: co obsahuje a k čemu je.
3. Zdrojový kód: pro každý balíček/modul seznam hlavních tříd a u každé 1 věta, co dělá.
4. Konfigurace, data a resources: soubory, formát, hlavní klíče.
5. Dokumentace a řídicí soubory (AGENTS.md, README, REQUIREMENTS.md, BLOCKED.md, PHASE*, .agents/, .opencode/ atd.): u každého 1 věta, co v něm je.
6. Testy: kde jsou, jaký framework, co pokrývají.
7. Stav: výstup git status --short (zkrácený na max. 15 řádků + počet zbytku), posledních 10 commitů, nedokončené části (TODO, BLOCKED).
8. Největší rizika nebo nesrovnalosti, které jsi zjistil (max. 5 bodů).

PRAVIDLA PRAVDIVOSTI:
- Uváděj jen to, co jsi opravdu přečetl nebo viděl ve výpisu. U všeho, co jsi jen odhadl z názvu souboru, připiš "(odhad)".
- Co nenajdeš, napiš "nenalezeno". Nevymýšlej názvy tříd, souborů ani funkcí.

FORMÁT VÝSTUPU:
- Česky, markdown, nadpisy 1 až 8 přesně podle pořadí výše, odrážky, žádné úvody ani závěrečné fráze.
- Celý výstup MUSÍ mít max. 6500 znaků. Pokud by byl delší, zkrať popisy tříd, ne strukturu.
- Na úplném konci jedna řádka: "HOTOVO: <počet přečtených souborů> souborů, <počet složek> složek".