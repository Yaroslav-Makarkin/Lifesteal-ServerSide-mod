import { Plugin } from "@opencode/plugin"
import { execFile } from "node:child_process"
import { mkdirSync, writeFileSync } from "node:fs"
import { join } from "node:path"

// OpenCode V2 plugin. After every successful edit of a .java file it runs
// `gradlew compileJava` and appends the result to the tool output the model reads.

const MUTATING = new Set(["edit", "write", "patch", "multiedit", "apply_patch"])

function runGradle(cwd, task) {
  return new Promise((resolve) => {
    const win = process.platform === "win32"
    const cmd = win ? "cmd" : "./gradlew"
    const args = win
      ? ["/c", "gradlew.bat", task, "-q", "--console=plain"]
      : [task, "-q", "--console=plain"]
    execFile(
      cmd,
      args,
      { cwd, timeout: 240000, maxBuffer: 10 * 1024 * 1024, windowsHide: true },
      (error, stdout, stderr) => {
        resolve({ ok: !error, output: String(stdout) + "\n" + String(stderr) })
      },
    )
  })
}

export default Plugin.define({
  id: "lifesteal.compile-gate",
  async setup(ctx) {
    const root = ctx.location.directory
    // Marker file: proves the plugin really loaded (check .opencode/compile-gate.loaded).
    try {
      mkdirSync(join(root, ".opencode"), { recursive: true })
      writeFileSync(join(root, ".opencode", "compile-gate.loaded"), new Date().toISOString() + "\n")
    } catch {}

    let javaTouched = false

    await ctx.tool.hook("execute.before", (event) => {
      if (!MUTATING.has(event.tool)) return
      let text = ""
      try {
        text = JSON.stringify(event.input ?? {})
      } catch {}
      if (text.includes(".java")) javaTouched = true
    })

    await ctx.tool.hook("execute.after", async (event) => {
      if (!javaTouched) return
      if (event.tool !== undefined && !MUTATING.has(event.tool)) return
      javaTouched = false
      if (event.status !== "completed") return

      const res = await runGradle(root, "compileJava")
      const note = res.ok
        ? "\n\n[COMPILE GATE] compileJava OK"
        : "\n\n[COMPILE GATE] compileJava FAILED. Fix these errors NOW, before editing any other file. " +
          "Do not guess: find the real declaration in the Minecraft sources (mcdev tools) and read its signature. " +
          "If you are in the middle of a change across several files, finish it and the gate will run again.\n\n" +
          res.output.trim().slice(0, 3500)

      const result = event.result ?? {}
      if (typeof result.content === "string") {
        event.result = { ...result, content: result.content + note }
      } else if (Array.isArray(result.content)) {
        event.result = { ...result, content: [...result.content, { type: "text", text: note }] }
      } else {
        event.result = { ...result, content: note }
      }
    })
  },
})
