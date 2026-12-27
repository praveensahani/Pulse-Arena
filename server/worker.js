// Source of the "pulse-server" Cloudflare Worker (relay for online rooms).
// Binding: Durable Object "ROOMS" -> class Room.
import { DurableObject } from "cloudflare:workers";

const MAX_PLAYERS = 6; // keep equal to MAX_ROOM_PLAYERS in the app

export class Room extends DurableObject {
  async fetch(request) {
    if (new URL(request.url).pathname === "/where") {
      const trace = await (await fetch("https://cloudflare.com/cdn-cgi/trace")).text();
      return new Response("Aapka network: " + (request.cf?.colo ?? "?") + "\nMatch server: " + (trace.match(/colo=(\w+)/)?.[1] ?? "?"));
    }
    if (request.headers.get("Upgrade") !== "websocket") {
      return new Response("WebSocket only", { status: 426 });
    }
    if (this.ctx.getWebSockets().length >= MAX_PLAYERS) {
      return new Response("Room full", { status: 403 });
    }
    const [client, server] = Object.values(new WebSocketPair());
    const id = crypto.randomUUID().slice(0, 8);
    this.ctx.acceptWebSocket(server, [id]);
    server.send("server\tYOU|" + id);
    this.sendAll("server\tJOINED|" + id, server);
    return new Response(null, { status: 101, webSocket: client });
  }

  // App sends "target<TAB>message"; target is a player id or *
  webSocketMessage(ws, data) {
    if (typeof data !== "string" || data.length > 4000) return;
    const tab = data.indexOf("\t");
    if (tab < 1) return;
    const target = data.slice(0, tab);
    const out = this.ctx.getTags(ws)[0] + "\t" + data.slice(tab + 1);
    if (target === "*") this.sendAll(out, ws);
    else for (const s of this.ctx.getWebSockets(target)) s.send(out);
  }

  webSocketClose(ws) {
    this.sendAll("server\tLEFT|" + this.ctx.getTags(ws)[0], ws);
  }

  webSocketError(ws) {
    this.webSocketClose(ws);
  }

  sendAll(text, except) {
    for (const s of this.ctx.getWebSockets()) {
      if (s === except) continue;
      try { s.send(text); } catch {}
    }
  }
}

export default {
  async fetch(request, env) {
    if (new URL(request.url).pathname === "/where") {
      return env.ROOMS.get(env.ROOMS.newUniqueId()).fetch(request);
    }
    const match = new URL(request.url).pathname.match(/^\/room\/([A-Z0-9]{4,8})$/);
    if (!match) return new Response("Pulse Arena server is running");
    return env.ROOMS.get(env.ROOMS.idFromName(match[1])).fetch(request);
  }
};
