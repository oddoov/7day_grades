import { readFileSync } from "node:fs";
import { defineConfig, loadEnv } from "vite";
import react from "@vitejs/plugin-react";

const notices = new Map(["LICENSE", "THIRD_PARTY_NOTICES.txt"].map(file => [
  file === "LICENSE" ? "LICENSE.txt" : file,
  readFileSync(new URL(`../${file}`, import.meta.url))
]));

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), "VITE_");
  if (env.VITE_SOURCE_URL && new URL(env.VITE_SOURCE_URL).protocol !== "https:") {
    throw new Error("VITE_SOURCE_URL 请填写公开可访问的 HTTPS 源码地址");
  }
  const proxy: Record<string, string> = { "/api": "http://127.0.0.1:8080" };
  if (env.VITE_MONITOR_ENABLED === "true") proxy["/monitor"] = "http://127.0.0.1:8796";
  return {
    plugins: [react(), {
      name: "seven-dg-distribution",
      transformIndexHtml() {
        if (env.VITE_MONITOR_ENABLED === "true") {
          return [{ tag: "script", attrs: { defer: true, src: "/monitor/7dg-status.js" }, injectTo: "body" }];
        }
      },
      configureServer(server) {
        server.middlewares.use((req, res, next) => {
          const content = notices.get(req.url?.slice(1) ?? "");
          if (!content) return next();
          res.setHeader("Content-Type", "text/plain; charset=utf-8");
          res.end(content);
        });
      },
      generateBundle() {
        for (const [fileName, source] of notices) {
          this.emitFile({ type: "asset", fileName, source });
        }
      }
    }],
    server: {
      host: "127.0.0.1",
      port: 5173,
      proxy
    }
  };
});
