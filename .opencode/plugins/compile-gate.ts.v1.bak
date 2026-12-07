import type { Plugin } from "@opencode-ai/plugin"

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
