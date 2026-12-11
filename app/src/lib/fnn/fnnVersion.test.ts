import { readFileSync } from "node:fs"
import { dirname, join } from "node:path"
import { fileURLToPath } from "node:url"
import { describe, expect, it } from "vitest"
import { FNN_VERSION } from "./types"

describe("bundled fnn version", () => {
  it("uses the same official release in the UI and the Rust node", () => {
    const here = dirname(fileURLToPath(import.meta.url))
    const rust = readFileSync(join(here, "../../../src-tauri/src/fnn/mod.rs"), "utf8")
    const match = rust.match(/pub const FNN_VERSION: &str = "([^"]+)";/)
    expect(match?.[1]).toBe(FNN_VERSION)
  })
})
