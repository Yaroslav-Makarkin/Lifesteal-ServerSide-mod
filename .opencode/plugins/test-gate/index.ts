import { Plugin } from "@opencode/plugin"
import { execFile } from "node:child_process"
import { appendFileSync, mkdirSync, readFileSync, readdirSync, statSync, writeFileSync } from "node:fs"
import { join } from "node:path"

// OpenCode V2 plugin: a "stop hook". When the main agent goes idle after it changed files,
// run deterministic checks + `gradlew build`. If anything fails, send the failure back to the
// agent as a new prompt (max 3 automatic attempts per user prompt). The agent cannot talk its
// way around an exit code.

const MAX_ATTEMPTS = 3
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
      { cwd, timeout: 600000, maxBuffer: 10 * 1024 * 1024, windowsHide: true },
      (error, stdout, stderr) => {
        resolve({ ok: !error, output: String(stdout) + "\n" + String(stderr) })
      },
    )
  })
}

function listJava(dir, out = []) {
  let entries = []
  try {
    entries = readdirSync(dir)
  } catch {
    return out
  }
  for (const name of entries) {
    const p = join(dir, name)
    let st
    try {
      st = statSync(p)
    } catch {
      continue
    }
    if (st.isDirectory()) listJava(p, out)
    else if (name.endsWith(".java")) out.push(p)
  }
  return out
}

// Deterministic checks that encode bugs this project already had.
function runChecks(root) {
  const failures = []
  const files = listJava(join(root, "src", "main", "java"))
  const read = (p) => {
    try {
      return readFileSync(p, "utf8")
    } catch {
      return ""
    }
  }
  let getOrCreateCalls = 0
  let createDirs = 0
  for (const f of files) {
    const text = read(f)
    const name = f.split(/[\\/]/).pop()
    if (text.toLowerCase().includes("translatable")) {
      failures.push("Check a: 'translatable' found in " + name + " (vanilla clients have no translations, use Component.literal).")
    }
    if (text.includes("setItem(0, 2")) {
      failures.push("Check c: 'setItem(0, 2' found in " + name + " (the second argument is stateId, not a slot).")
    }
    if (name === "LifeSteal.java" && text.includes("getOrCreate(")) getOrCreateCalls++
    if (name === "PlayerDataManager.java" && text.includes("createDirectories")) createDirs++
  }
  if (files.length > 0 && getOrCreateCalls === 0) {
    failures.push("Check b: LifeSteal.java never calls getOrCreate( (player records would never be created).")
  }
  if (files.length > 0 && createDirs === 0) {
    failures.push("Check d: PlayerDataManager.java has no createDirectories (the world/lifesteal folder would not exist).")
  }
  return failures
}

export default Plugin.define({
  id: "lifesteal.test-gate",
  async setup(ctx) {
    const root = ctx.location.directory
    const logFile = join(root, ".opencode", "test-gate.log")
    const log = (msg) => {
      try {
        mkdirSync(join(root, ".opencode"), { recursive: true })
        appendFileSync(logFile, new Date().toISOString() + " " + msg + "\n")
      } catch {}
    }
    try {
      mkdirSync(join(root, ".opencode"), { recursive: true })
      writeFileSync(join(root, ".opencode", "test-gate.loaded"), new Date().toISOString() + "\n")
    } catch {}
    log("plugin loaded")

    const dirty = new Map() // sessionID (or "*") -> files were changed since the last gate run
    const attempts = new Map()
    const running = new Set()

    await ctx.tool.hook("execute.before", (event) => {
      if (!MUTATING.has(event.tool)) return
      dirty.set(event.sessionID ?? "*", true)
    })

    // A real user prompt resets the attempt counter; the gate's own prompts do not.
    await ctx.session.hook("prompt", (event) => {
      const text = (event.prompt && event.prompt.text) || ""
      if (!text.startsWith("[TEST GATE]") && event.sessionID) attempts.delete(event.sessionID)
    })

    async function handleIdle(event) {
      const sessionID =
        event.sessionID ??
        (event.properties && event.properties.sessionID) ??
        (event.data && event.data.sessionID) ??
        (event.session && event.session.id)
      if (!sessionID) {
        log("idle event without a session id: " + JSON.stringify(event).slice(0, 300))
        return
      }
      if (running.has(sessionID)) return
      if (!dirty.get(sessionID) && !dirty.get("*")) return

      // Subagent sessions (verifier) are not gated.
      try {
        const info = await ctx.session.get({ sessionID })
        const s = (info && info.data) || info || {}
        if (s.parentID || s.parentId || s.parent) return
      } catch {}

      running.add(sessionID)
      try {
        dirty.delete(sessionID)
        dirty.delete("*")
        const used = attempts.get(sessionID) ?? 0
        if (used >= MAX_ATTEMPTS) {
          log("giving up after " + used + " attempts (session " + sessionID + ")")
          return
        }

        const failures = runChecks(root)
        const build = await runGradle(root, "build")
        if (!build.ok) failures.push("gradlew build FAILED:\n" + build.output.trim().slice(-3000))

        if (failures.length === 0) {
          log("PASS (session " + sessionID + ")")
          attempts.delete(sessionID)
          return
        }

        attempts.set(sessionID, used + 1)
        dirty.set(sessionID, true) // check again when the agent stops next time
        log("FAIL attempt " + (used + 1) + ": " + failures.length + " problem(s)")
        await ctx.session.prompt({
          sessionID,
          text:
            "[TEST GATE] Your work is NOT done: the automatic checks failed (attempt " +
            (used + 1) + " of " + MAX_ATTEMPTS + ").\n\n" +
            failures.join("\n\n") +
            "\n\nFix the root cause (follow the systematic-debugging skill), rebuild, and do not claim that anything works " +
            "until these checks pass. Follow test-driven-development for pure logic; never weaken tests to silence the gate, " +
            "and do not edit gate files or .opencode/.",
        })
      } catch (err) {
        log("gate error: " + (err && err.message ? err.message : String(err)))
      } finally {
        running.delete(sessionID)
      }
    }

    const controller = new AbortController()
    void (async () => {
      try {
        for await (const event of ctx.event.subscribe({ signal: controller.signal })) {
          if (event.type === "session.idle") void handleIdle(event)
        }
      } catch (err) {
        log("event stream ended: " + (err && err.message ? err.message : String(err)))
      }
    })()
    return () => controller.abort()
  },
})
