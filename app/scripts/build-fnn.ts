/**
 * Compile fnn from a local Fiber checkout. Releases and CI use `bun run fetch-fnn`.
 *
 *   bun run build-fnn
 *   bun run build-fnn -- --source /path/to/fiber
 */

import { execSync } from "node:child_process"
import { join } from "node:path"

function sourcePath(): string {
  const flag = process.argv.indexOf("--source")
  if (flag !== -1 && process.argv[flag + 1]) {
    return process.argv[flag + 1]
  }
  if (process.env.FIBER_SRC) {
    return process.env.FIBER_SRC
  }
  return join(import.meta.dirname, "..", "..", "..", "fiber")
}

function main(): void {
  const source = sourcePath()
  const script = process.platform === "win32" ? "build-fnn-sidecar.ps1" : "build-fnn-sidecar.sh"
  const command =
    process.platform === "win32"
      ? `powershell -NoProfile -ExecutionPolicy Bypass -File "${join(import.meta.dirname, script)}"`
      : `bash "${join(import.meta.dirname, script)}"`

  execSync(command, {
    stdio: "inherit",
    env: {
      ...process.env,
      FIBER_SRC: source,
      STUDIO_APP: join(import.meta.dirname, ".."),
    },
  })
}

main()
