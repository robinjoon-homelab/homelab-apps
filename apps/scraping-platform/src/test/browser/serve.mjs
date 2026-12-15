// Serve only test and application scripts, never the repository or runtime configuration.
import { createServer } from "node:http";
import { readFile } from "node:fs/promises";

function resource(path) {
    if (path === "/") return "./index.html";
    if (path === "/homelab.test.js") return "./homelab.test.js";
    if (path === "/ui/api.js") return "../../../../../platform/thymeleaf-kit/src/main/resources/static/ui/api.js";
    if (/^\/app\/homelab[-a-z]*\.js$/.test(path)) return "../../main/resources/static" + path;
}

const server = createServer(async (request, response) => {
    const file = resource(request.url);
    if (!file) return response.writeHead(404).end();
    try {
        const source = await readFile(new URL(file, import.meta.url));
        response.writeHead(200, {
            "Content-Type": (file.endsWith(".html") ? "text/html" : "text/javascript") + "; charset=utf-8",
            "Cache-Control": "no-store",
            "Content-Security-Policy": "default-src 'none'; script-src 'self'; connect-src 'none'",
        });
        response.end(source);
    } catch {
        response.writeHead(500).end();
    }
});

server.listen(0, "127.0.0.1", () => console.log(`http://127.0.0.1:${server.address().port}/`));
