// Run with Node.js from the repository root. WeChat DevTools is still needed for runtime testing.
import { readFileSync, readdirSync, existsSync } from "node:fs";
import { join, dirname, resolve, relative } from "node:path";
import { fileURLToPath } from "node:url";
import { spawnSync } from "node:child_process";
import assert from "node:assert/strict";

const base = fileURLToPath(new URL("../miniapp", import.meta.url));
const load = path => JSON.parse(readFileSync(path, "utf8"));
const files = [];
function collect(directory) {
  for (const entry of readdirSync(directory, { withFileTypes: true })) {
    if (entry.name.startsWith(".") || entry.name === "node_modules") continue;
    const path = join(directory, entry.name);
    if (entry.isDirectory()) collect(path);
    else if (entry.isFile() && entry.name !== "project.private.config.json") files.push(path);
  }
}
collect(base);
const pages = new Set(load(join(base, "app.json")).pages);
const json = files.filter(f => f.endsWith(".json"));
const js = files.filter(f => f.endsWith(".js"));
json.forEach(load);
for (const route of pages) {
  for (const extension of [".wxml", ".js"]) {
    assert(existsSync(join(base, route + extension)), `Missing file: ${route}${extension}`);
  }
}
for (const path of js) {
  const result = spawnSync(process.execPath, ["--check", path], { encoding: "utf8" });
  assert.equal(result.status, 0, result.stderr);
  const text = readFileSync(path, "utf8");
  for (const [, ref] of text.matchAll(/require\(["'](\.[^"']+)["']\)/g)) {
    const file = resolve(dirname(path), ref);
    assert(existsSync(file) || existsSync(file + ".js"), `Missing import: ${relative(base, path)} -> ${ref}`);
  }
  for (const [, ref] of text.matchAll(/url:\s*["'\x60]\/(pages\/[\w/-]+)/g)) {
    assert(pages.has(ref), `Page not registered: ${ref}`);
  }
}
console.log(`Mini Program OK: ${pages.size} pages, ${js.length} JavaScript and ${json.length} JSON files`);
