#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
setup_agent.py - nasadí do projektu LifeSteal verifier agenta, příkaz /verify,
compile gate, skills, MCP (mcdev) a pravidla 9 a 10 do AGENTS.md.

Použití (v kořeni projektu nebo s cestou):
  python setup_agent.py
  python setup_agent.py "C:\\Users\\jaros\\Desktop\\LifeSteal"

Přepínače:
  --no-mcdev        nenainstalovat mcdev-mcp
  --no-gensources   nespouštět gradlew genSources
  --omo             navíc přidat oh-my-opencode (doporučeno až nakonec, na git větvi)
  --mcdev-dir DIR   kam naklonovat mcdev-mcp (výchozí C:/tools/mcdev-mcp)
  --mc-version VER  verze Minecraftu pro mcdev (výchozí 26.3)

Každý přepsaný soubor se předtím zazálohuje jako <soubor>.bak. Skript je bezpečné
spustit víckrát. Před spuštěním doporučuji git commit.
"""
import argparse
import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

# ---------------------------------------------------------------- obsah souborů

MANAGED = {
    ".opencode/agents/verifier.md": r'''---
description: Read-only auditor. Checks in the actual code that every requirement of a phase is implemented AND wired in. Never edits files.
mode: subagent
temperature: 0.1
steps: 40
permission:
  edit: deny
  write: deny
  bash:
    "*": deny
    "git diff*": allow
    "git log*": allow
    "git status*": allow
---

You are an independent verifier. You did not write this code and you do not trust anyone who says it works.

## Hard rules
1. You are read-only. Never edit, create or delete anything. If something is missing, report it; someone else fixes it.
2. Evidence is only source code you have just read with your tools. Comments, commit messages, notes, summaries, earlier chat claims and file names are NOT evidence.
3. Every claim needs `path:line`. If you cannot give it, the status is NOT IMPLEMENTED. Never write "probably" or "should work".
4. Do not be generous. A half-done item is PARTIAL, not done.

## Procedure
1. Split the requirements you were given into numbered items, one testable statement each. Do not merge items.
2. For each item find the implementation with grep/glob/read and note `path:line`.
3. Wiring check. Existing code is not enough, it must be reachable from an entrypoint. For every class, method, handler, mixin, command and config field behind an item, find at least one real call site or registration: ModInitializer, event registration, `fabric.mod.json`, the mixins json, command registration. A method that is defined but never called is NOT WIRED.
4. State check. For every stored state (map, file, player record) find where it is CREATED, where it is WRITTEN and where it is READ. Something that is read but never created is a bug.
5. API check. For every Minecraft or Fabric call in the item, check argument order and meaning against the project sources (genSources output) when available. If you cannot verify a signature, say UNVERIFIED instead of guessing.
6. Look for dead duplicates: the same logic implemented in two places that can diverge.

## Output format (exactly this, nothing else before it)
| # | Requirement | Status | Evidence (path:line) | Wired from (path:line) |
Status is one of: IMPLEMENTED, PARTIAL, NOT WIRED, NOT IMPLEMENTED, UNVERIFIED.

Then a section `Problems` with one line per non-IMPLEMENTED row: what exactly is missing and where it should go.

Last line: `VERDICT: PASS` only if every row is IMPLEMENTED with both evidence columns filled. Otherwise `VERDICT: FAIL`.
''',
    ".opencode/commands/verify.md": r'''---
description: Independent check that the requirements are really in the code and wired in (default list: REQUIREMENTS.md)
agent: verifier
subtask: true
---

Verify the requirements below against the code in this repository. Read the code yourself, trust nothing else.

Requirements, or a path to the file that lists them. If this is empty, read REQUIREMENTS.md in the project root and use its list. Never ask the user for the requirements.

$ARGUMENTS

Follow your procedure and return the table, the Problems section and the VERDICT line.
''',
    "REQUIREMENTS.md": r'''# LifeSteal requirements (checked by /verify)

R1. Server-side only: no client entrypoint, no client mixins, no custom registered items, blocks or entities.
R2. Config file loads, creates defaults when missing, and validates: starting hearts, min hearts, max hearts, hearts gained per kill, hearts lost per death, kill attribution window, heart item id, loseHeartOnNonPlayerDeath.
R3. A player record with the starting hearts is created on the first join (the record must really be created, not only read), saved in the world folder, loaded on server start and saved on server stop.
R4. Max health follows the stored hearts on join, on respawn and after any change of hearts.
R5. Kill attribution: direct melee by a player counts, a projectile counts for its owner, an explosion counts for the TNT owner, an indirect death inside the attribution window counts for the last attacker, no player means no killer, suicide counts for nobody.
R6. On a kill the victim loses hearts per config and the killer receives a heart ITEM (vanilla item with custom data, custom name and lore, no legacy NBT API). The killer's kills and the victim's deaths are recorded.
R7. A victim at the minimum hearts loses nothing, no heart item drops and there is no ban.
R8. Using the heart item consumes exactly one item, adds hearts up to the configured maximum, sends a message, and does nothing when the player is at the maximum.
R9. A death without a player killer takes a heart only when loseHeartOnNonPlayerDeath is true, and nobody receives a heart.
R10. Kit items cannot be modified in the anvil, and no other item can be lost or deleted by that protection.
R11. Admin command /lifesteal sethearts <player> <hearts> works for operators only, clamps to min and max, and applies the max health.
R12. /menu command (available to all players) opens a locked 3-row chest-style GUI, all texts via Component.literal:
 a) Info: the player's hearts, kills and deaths.
 b) Shop: stone and dirt, each sold for diamond ore or deepslate diamond ore (both accepted), amounts and prices from config.
 c) Kit button: one purchase gives iron helmet, chestplate, leggings, boots, diamond sword, 1 golden apple and 2 ender pearls, all marked lifesteal_kit, with Curse of Vanishing and light PvP enchants (armor Protection I, sword Sharpness I).
 d) Payment: total ore is checked first, then exactly the price is removed (diamond ore first, then deepslate); nothing is removed on failure; a purchase with not enough free inventory space is refused before charging.
 e) A player who already carries any lifesteal_kit item (inventory, armor, offhand) cannot buy another kit.
 f) The GUI is fully locked: no item can be taken, placed, shift-clicked, dragged, swapped by number key or double-clicked, in the GUI or in the player's own inventory slots while it is open.
R13. Player data save creates the world/lifesteal folder when it does not exist.
R14. No Component.translatable with mod-own keys anywhere (vanilla clients have no translations); every player-facing message is Component.literal.
''',
    ".opencode/plugins/compile-gate.ts": r'''import type { Plugin } from "@opencode-ai/plugin"

// Po každé úpravě .java souboru spustí překlad a výsledek připojí k výstupu nástroje,
// takže model chybu uvidí hned, ne až na konci fáze.
const pending = new Map<string, string>()

export const CompileGate: Plugin = async ({ $, directory, worktree }) => {
  const root = worktree ?? directory
  return {
    "tool.execute.before": async (input: any, output: any) => {
      if (input.tool === "edit" || input.tool === "write") {
        pending.set(input.callID, String(output?.args?.filePath ?? ""))
      }
    },
    "tool.execute.after": async (input: any, output: any) => {
      const file = pending.get(input.callID)
      pending.delete(input.callID)
      if (!file || !file.endsWith(".java")) return

      const r = await $`cmd /c gradlew.bat compileJava -q --console=plain`.cwd(root).nothrow().quiet()
      const text = (r.stdout.toString() + "\n" + r.stderr.toString()).trim()

      if (r.exitCode === 0) {
        output.output += "\n\n[COMPILE GATE] compileJava OK"
      } else {
        output.output +=
          "\n\n[COMPILE GATE] compileJava FAILED. Fix these errors NOW, before editing any other file. " +
          "Do not guess: find the real declaration in the Minecraft sources and read its signature. " +
          "If you are in the middle of a change across several files, finish it and the gate will run again.\n\n" +
          text.slice(0, 3500)
      }
    },
  }
}
''',
    ".opencode/skills/verification-before-completion/SKILL.md": r'''---
name: verification-before-completion
description: Use before you claim that any work is done, fixed, implemented, compiling or working. Requires fresh evidence (command output, file:line, call site) instead of statements like "should work".
---

# Verification before completion

You may not say that something is done, fixed, implemented, compiling or working unless you ran the check in THIS turn and read its output. Words like "should", "probably", "I believe" and "looks correct" are not allowed in a completion report.

## What counts as evidence
- "It compiles": the output of `.\gradlew.bat compileJava` with exit code 0, run after your last edit.
- "The build passes": `.\gradlew.bat build` ending with BUILD SUCCESSFUL, run after your last edit.
- "Tests pass": the output of `.\gradlew.bat test`, run after your last edit.
- "The mod loads": the `.\gradlew.bat runServer` log lines that show the mod loaded and no ERROR or Exception from lifesteal. Stop the server afterwards.
- "Requirement X is implemented": the file:line of the implementation AND the file:line where it is called or registered. Defined but never called means NOT implemented.
- "The bug is fixed": the same command or condition that failed before now succeeds, and you show the output.
- "The phase is done": /verify returned VERDICT: PASS in this session, the build is OK and the server runs.

## Procedure
1. Write down every claim you are about to make.
2. For each claim run the command or open the file now. Results from before any later edit are stale.
3. Read the whole output, not only the last line. Look for warnings and errors from your own classes.
4. If the evidence contradicts the claim, do not report. Fix it and repeat from step 2.
5. Report each claim together with its evidence: the command and the key output line, or file:line.

## What you cannot verify
You cannot join the game. Anything that needs a player (GUI clicks, kills, anvil, respawn, restart persistence) is NOT VERIFIED. List it under "Needs manual test" with exact steps. Never write that it works.

## Forbidden
- Editing REQUIREMENTS.md, the verifier files or the tests to make a check pass.
- Skipping a check because the change was small.
- Reporting from memory of an earlier run.
- Reporting success when a command timed out or was cut off. Say that it timed out and what you did not see.
''',
    ".opencode/skills/systematic-debugging/SKILL.md": r'''---
name: systematic-debugging
description: Use when a build fails, an exception or crash appears, a mixin does not apply or behavior is wrong. Finds the root cause with evidence before changing code, one change at a time.
---

# Systematic debugging

No fix without a root cause. Guessing and stacking changes is how bugs like a wrong argument order that deleted items got in.

## Phase 1: Read the evidence
1. Read the complete error. Compile error: file, line, the symbol and location lines. Runtime: the first stack frame in com.jarda.lifesteal and the "Caused by" line. Crash: the newest file in run/crash-reports/. Log: run/logs/latest.log.
2. Write down what you expected and what happened.

## Phase 2: Reproduce
Reproduce with the same command that showed the problem (compileJava, runServer or test). If you cannot reproduce it, say so. Do not fix blindly.

## Phase 3: Find the cause
1. Trace backwards from the error to the first wrong value or call.
2. If a Minecraft or Fabric API is involved, check API-NOTES.md, then open the real declaration in the sources (or use the mcdev MCP tools) and read the signature and the argument order.
3. Compare with a similar call that already works in this project.
4. Write one hypothesis: "X happens because Y". Find evidence that confirms or rejects it (log line, print, test).

## Phase 4: Fix
1. Change one thing, for that cause only.
2. Rebuild and rerun the same reproduction.
3. If it fails or something else breaks, revert that change (do not stack another on top) and return to phase 3 with the new evidence.
4. After 3 failed attempts stop and ask the user (rule 7). Give: the error, what you tried, what the evidence says.
5. If the logic has no Minecraft imports, add a regression test.

## Typical causes in this project
- Wrong argument order or meaning in a Minecraft call, for example setItem(slot, stateId, stack).
- An import from the wrong package. Verify it in the sources.
- A value that is read but never created (a map or record that is never filled).
- A folder that does not exist before a file is written.
- A mixin target or signature that differs from the sources.
- Gson trying to serialize a Path. Such fields must be transient.
- Component.translatable with the mod's own key shows the raw key on vanilla clients.
''',
}

# vytvoří se jen když chybí (ať nepřepíšeme poznatky, které agent zapsal)
CREATE_ONLY = {
    "API-NOTES.md": r'''# API notes (verified in the project sources or by a successful build)

Read this file before using any Minecraft or Fabric API. After you verify a new signature in the sources, append one line here. Never write a line you did not verify.

Sources: run `.\gradlew.bat genSources` once, find the sources location and write its path here: (TODO)

- AbstractContainerMenu.setItem(int slotIndex, int stateId, ItemStack) - the second argument is the stateId, NOT a slot. To clear the anvil result use getSlot(2).set(ItemStack.EMPTY).
- net.minecraft.world.MenuProvider - this is the package in 26.3 (not world.inventory).
- ServerPlayer.drop(ItemStack, boolean, net.minecraft.util.Prediction) - compiles in LifeSteal.java.
''',
}

OMO_CONFIG = r'''{
  "disabled_hooks": ["comment-checker", "auto-update-checker", "startup-toast", "session-notification"]
}
'''

RULE9 = r'''9. Verify loop. After every phase, and before you report anything as done:
   a. Run `/verify` with the requirements of the phase.
   b. For every row that is not IMPLEMENTED, fix it yourself, then run `/verify` again.
   c. Repeat until the verifier returns VERDICT: PASS. Maximum 3 loops; after that stop, keep the working code and ask me (see rule 7).
   d. Only after PASS run the build and runServer from rule 4.
   e. Your report must paste the final verifier table unchanged. Never edit the verifier files and never write the table yourself.
   f. Never report a phase as done on your own word. Done means: verifier PASS, build OK, server runs.
'''
RULE10 = r'''10. Compile gate, API notes, skills.
   a. After every .java edit the compile gate appends the compile result to the tool output. Fix every error before you touch another file.
   b. Before you use any Minecraft or Fabric class, method or constant that is not already used in this project, find its declaration in the sources (path in API-NOTES.md) and read the signature. Never use an import, a name or an argument order from memory.
   c. After you verify something new, append one line to API-NOTES.md.
   d. Pure logic (payment, kill attribution, clamping) lives in classes without Minecraft imports and has JUnit tests. Run .\gradlew.bat test before /verify.
   e. One requirement or one file per step. Build between steps.
   f. If the mcdev MCP is available: call mc_set_version once per session, then use mc_get_class and mc_get_method to read a declaration before you use it.
   g. Before you report anything as done follow the verification-before-completion skill. When something fails follow the systematic-debugging skill.
'''

# ---------------------------------------------------------------- pomocné funkce


def run(cmd, cwd=None):
    print("  > " + " ".join(str(c) for c in cmd))
    try:
        return subprocess.run([str(c) for c in cmd], cwd=cwd).returncode
    except Exception as e:  # chybějící program apod.
        print("  chyba: %s" % e)
        return 1


def write_text(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def backup(path):
    shutil.copy2(path, str(path) + ".bak")


def write_managed(root, rel, text, report):
    p = root / rel
    if p.exists():
        if p.read_text(encoding="utf-8") == text:
            report.append("beze změny   " + rel)
            return
        backup(p)
        write_text(p, text)
        report.append("přepsáno     %s (záloha %s.bak)" % (rel, rel))
    else:
        write_text(p, text)
        report.append("vytvořeno    " + rel)


def update_agents(root, report):
    p = root / "AGENTS.md"
    new9 = RULE9.rstrip("\n").split("\n")
    new10 = RULE10.rstrip("\n").split("\n")
    if not p.exists():
        write_text(p, "\n".join(new9 + [""] + new10) + "\n")
        report.append("vytvořeno    AGENTS.md (nenalezen, obsahuje jen pravidla 9 a 10)")
        return
    raw = p.read_bytes().decode("utf-8")
    nl = "\r\n" if "\r\n" in raw else "\n"
    lines = raw.replace("\r\n", "\n").split("\n")
    original = list(lines)

    def find(prefix):
        for i, line in enumerate(lines):
            if line.startswith(prefix):
                return i
        return -1

    def block_end(i):
        j = i + 1
        while j < len(lines) and lines[j].startswith((" ", "\t")):
            j += 1
        return j

    def append(block):
        while lines and lines[-1].strip() == "":
            lines.pop()
        lines.append("")
        lines.extend(block)
        lines.append("")

    if find("9. Verify loop") < 0:
        append(new9)
        report.append("AGENTS.md    přidáno pravidlo 9 (na konec souboru)")
    else:
        report.append("AGENTS.md    pravidlo 9 už je")

    i = find("10. Compile gate")
    if i < 0:
        append(new10)
        report.append("AGENTS.md    přidáno pravidlo 10 (na konec souboru)")
    else:
        j = block_end(i)
        if lines[i:j] != new10:
            lines[i:j] = new10
            report.append("AGENTS.md    pravidlo 10 aktualizováno")
        else:
            report.append("AGENTS.md    pravidlo 10 už je aktuální")

    if lines != original:
        backup(p)
        with open(p, "w", encoding="utf-8", newline="") as f:
            f.write(nl.join(lines))


def create_only(root, report):
    for rel, text in CREATE_ONLY.items():
        p = root / rel
        if p.exists():
            report.append("ponecháno    %s (už existuje)" % rel)
        else:
            write_text(p, text)
            report.append("vytvořeno    " + rel)


def find_sources_jar(root):
    dirs = [root / ".gradle" / "loom-cache", Path.home() / ".gradle" / "caches" / "fabric-loom"]
    found = []
    for d in dirs:
        if d.exists():
            for f in d.rglob("*sources*.jar"):
                if "minecraft" in f.name.lower():
                    found.append(f)
    if not found:
        return None
    return max(found, key=lambda f: f.stat().st_mtime)


def gen_sources(root, report):
    if os.name == "nt":
        cmd = ["cmd", "/c", "gradlew.bat", "genSources"]
    else:
        cmd = ["./gradlew", "genSources"]
    if run(cmd, root) != 0:
        report.append("genSources   SELHALO (pusť ručně: .\\gradlew.bat genSources)")
        return
    jar = find_sources_jar(root)
    if not jar:
        report.append("genSources   doběhlo, ale sources jar jsem nenašel - cestu doplň do API-NOTES.md ručně")
        return
    notes = root / "API-NOTES.md"
    text = notes.read_text(encoding="utf-8")
    out = []
    done = False
    for line in text.split("\n"):
        if line.startswith("Sources:"):
            out.append("Sources: %s" % str(jar).replace("\\", "/"))
            done = True
        else:
            out.append(line)
    if done:
        write_text(notes, "\n".join(out))
    report.append("genSources   OK, zdrojáky: %s" % jar)


def find_entry(dest):
    candidates = []
    pkg = dest / "package.json"
    if pkg.exists():
        try:
            main = json.loads(pkg.read_text(encoding="utf-8")).get("main")
            if main:
                candidates.append(main)
        except Exception:
            pass
    candidates.append("dist/index.js")
    for c in candidates:
        f = dest / c
        if f.exists():
            return str(f).replace("\\", "/")
    return None


def install_mcdev(args, report):
    git, node, npm = shutil.which("git"), shutil.which("node"), shutil.which("npm")
    if not (git and node and npm):
        report.append("mcdev        PŘESKOČENO (v PATH chybí git, node nebo npm)")
        return None
    if args.mcdev_dir:
        dest = Path(args.mcdev_dir)
    elif os.name == "nt":
        dest = Path("C:/tools/mcdev-mcp")
    else:
        dest = Path.home() / "tools" / "mcdev-mcp"
    if not dest.exists():
        dest.parent.mkdir(parents=True, exist_ok=True)
        if run([git, "clone", "https://github.com/weikengchen/mcdev-mcp", dest]) != 0:
            report.append("mcdev        git clone selhal")
            return None
    if run([npm, "install"], dest) != 0 or run([npm, "run", "build"], dest) != 0:
        report.append("mcdev        npm install/build selhal")
        return None
    cli = dest / "dist" / "cli.js"
    if not cli.exists():
        report.append("mcdev        dist/cli.js nenalezen - podívej se do README mcdev-mcp")
        return None
    if run([node, cli, "init", "-v", args.mc_version], dest) != 0:
        report.append("mcdev        init selhal (verze %s nejspíš není podporována) - MCP se nenastavuje" % args.mc_version)
        return None
    entry = find_entry(dest)
    if not entry:
        report.append("mcdev        nenašel jsem vstupní soubor serveru - nastav MCP ručně")
        return None
    report.append("mcdev        nainstalováno v %s" % dest)
    return entry


def merge_opencode_json(root, mcp_entry, add_omo, report):
    if not mcp_entry and not add_omo:
        return
    p = root / "opencode.json"
    if (root / "opencode.jsonc").exists() and not p.exists():
        report.append("opencode.jsonc nalezen (komentáře) - přidej ručně blok mcp/plugin podle opencode.mcp-snippet.json")
        return
    data = {"$schema": "https://opencode.ai/config.json"}
    existed = p.exists()
    if existed:
        try:
            data = json.loads(p.read_text(encoding="utf-8"))
        except Exception as e:
            report.append("opencode.json nejde přečíst (%s) - přidej ručně mcp/plugin" % e)
            return
    changed = False
    if mcp_entry:
        mcp = data.setdefault("mcp", {})
        if "mcdev" not in mcp:
            mcp["mcdev"] = {"type": "local", "command": ["node", mcp_entry], "enabled": True}
            changed = True
    if add_omo:
        plugins = data.setdefault("plugin", [])
        if "oh-my-opencode" not in plugins:
            plugins.append("oh-my-opencode")
            changed = True
    if changed:
        if existed:
            backup(p)
        write_text(p, json.dumps(data, indent=2, ensure_ascii=False) + "\n")
        report.append("opencode.json aktualizováno" + (" (záloha .bak)" if existed else " (vytvořeno)"))
    else:
        report.append("opencode.json beze změny")


def main():
    ap = argparse.ArgumentParser(description="Nasazení agent setupu do projektu LifeSteal")
    ap.add_argument("project", nargs="?", default=".")
    ap.add_argument("--no-mcdev", action="store_true")
    ap.add_argument("--no-gensources", action="store_true")
    ap.add_argument("--omo", action="store_true")
    ap.add_argument("--mcdev-dir", default=None)
    ap.add_argument("--mc-version", default="26.3")
    args = ap.parse_args()

    root = Path(args.project).resolve()
    if not (root / "build.gradle").exists() and not (root / "build.gradle.kts").exists():
        sys.exit("V '%s' není build.gradle. Spusť skript v kořeni projektu nebo zadej cestu." % root)
    print("Projekt: %s\n" % root)

    report = []
    for rel, text in MANAGED.items():
        write_managed(root, rel, text, report)
    create_only(root, report)
    update_agents(root, report)

    if args.omo:
        write_managed(root, ".opencode/oh-my-opencode.json", OMO_CONFIG, report)

    if not args.no_gensources:
        print("\n== genSources (může trvat několik minut) ==")
        gen_sources(root, report)

    mcp_entry = None
    if not args.no_mcdev:
        print("\n== mcdev-mcp (může trvat několik minut) ==")
        mcp_entry = install_mcdev(args, report)
    merge_opencode_json(root, mcp_entry, args.omo, report)

    print("\n================ VÝSLEDEK ================")
    for line in report:
        print(line)
    print("\nDalší kroky:")
    print("1. Restartuj opencode.")
    print("2. Test compile gate: nech agenta dát do .java souboru záměrnou syntaktickou chybu,")
    print("   v odpovědi nástroje se musí objevit [COMPILE GATE] compileJava FAILED.")
    print("3. Zeptej se agenta, jaké skills vidí (mají být dva) a spusť /verify.")
    if args.omo:
        print("4. oh-my-opencode: po restartu zopakuj test z bodu 2, jestli compile gate pořád hlásí.")


if __name__ == "__main__":
    main()
