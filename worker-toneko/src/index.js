import legacyWorker from "./legacy.js";
import { handleMailRequest } from "./mail.js";

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    if (url.pathname.startsWith("/mail/") || url.pathname === "/mail") {
      return handleMailRequest(request, env);
    }
    return legacyWorker.fetch(request, env, ctx);
  },
};
