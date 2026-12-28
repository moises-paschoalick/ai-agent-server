#!/usr/bin/env python3
"""A local WhatsApp, to use a WhatsApp channel without an account at Meta. Only the standard library (Python 3.8+).

It plays both sides of Meta: a fake Graph API, which the server calls to answer (AGENT_WHATSAPP_API_URL points
here), and the sender of signed notifications to the webhook of the channel. See docs/guide/whatsapp.md.
"""
import argparse
import hashlib
import hmac
import json
import mimetypes
import os
import re
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HELP = """Type a text to send it, or:
  /audio FILE.ogg|FILE.mp3   a voice note        /image FILE.jpg|FILE.png [caption]
  /pdf FILE.pdf [caption]    a document          /again   the last notification again, as Meta does
  /verify TOKEN              checks the webhook  /hide    hides or shows the number of the person
  /fail CODE                 refuses the next message of the server (131047: closed window, 130429: limit)
  /undelivered CODE          accepts the next message and then tells it was not delivered (130497: country)
  /quit"""

MAX_BODY = 32 * 1024 * 1024
PRINT = threading.Lock()


def show(text):
    with PRINT:
        print(text, flush=True)


class Meta:
    """What the two sides share."""

    def __init__(self, args):
        self.args = args
        self.media = {}
        self.fail = None
        self.undelivered = None
        self.hidden = False
        self.last = None

    # --- Sender ---

    def notify(self, fields):
        person = "BR." + self.args.sender
        contact = {"profile": {"name": self.args.name}, "user_id": person}
        message = {"id": "wamid.sim." + uuid.uuid4().hex, "timestamp": str(int(time.time())), "from_user_id": person}
        if not self.hidden:
            contact["wa_id"] = message["from"] = self.args.sender
        message.update(fields)
        self.last = self.envelope({"contacts": [contact], "messages": [message]})
        self.deliver(self.last)

    def envelope(self, fields):
        value = {"messaging_product": "whatsapp",
                 "metadata": {"display_phone_number": "15550000000", "phone_number_id": self.args.phone_id}}
        value.update(fields)
        return json.dumps({"object": "whatsapp_business_account",
                           "entry": [{"id": "0", "changes": [{"field": "messages", "value": value}]}]}).encode()

    def deliver(self, body):
        if body is None:
            show("Nothing was sent yet.")
            return
        signature = hmac.new(self.args.app_secret.encode(), body, hashlib.sha256).hexdigest()
        self.call(urllib.request.Request(self.args.webhook, body, {
            "Content-Type": "application/json", "X-Hub-Signature-256": "sha256=" + signature}))

    def tell_undelivered(self, message_id, message, code):
        error = {"code": code, "title": "Simulated failure", "message": "Simulated failure",
                 "error_data": {"details": "Simulated failure of the delivery"}}
        status = {"id": message_id, "status": "failed", "timestamp": str(int(time.time())), "recipient_id": self.args.sender, "errors": [error]}
        if "biz_opaque_callback_data" in message:
            status["biz_opaque_callback_data"] = message["biz_opaque_callback_data"]
        show("  (not delivered: %d)" % code)
        self.deliver(self.envelope({"statuses": [status]}))

    def verify(self, token):
        challenge = uuid.uuid4().hex
        query = urllib.parse.urlencode({"hub.mode": "subscribe", "hub.verify_token": token, "hub.challenge": challenge})
        answer = self.call(urllib.request.Request(self.args.webhook + "?" + query))
        if answer is not None:
            show("Webhook verified." if answer == challenge else "The webhook did not return the challenge.")

    @staticmethod
    def call(request):
        """The body of a 2xx answer; None after telling what went wrong."""
        try:
            with urllib.request.urlopen(request, timeout=20) as response:
                body = response.read().decode("utf-8", "replace")
                show("  -> webhook: HTTP %d" % response.status)
                return body
        except urllib.error.HTTPError as e:
            hint = {401: " (wrong app secret or channel)", 403: " (wrong verify token or channel)"}.get(e.code, "")
            show("  -> webhook: HTTP %d%s" % (e.code, hint))
        except (OSError, ValueError) as e:
            show("  -> webhook: no answer (%s)" % e)
        return None

    def send_file(self, kind, path, caption):
        try:
            with open(os.path.expanduser(path), "rb") as f:
                content = f.read()
        except OSError as e:
            show("Could not read the file: %s" % e.strerror)
            return
        mime = {"audio": {".ogg": "audio/ogg; codecs=opus", ".opus": "audio/ogg; codecs=opus", ".mp3": "audio/mpeg"},
                "document": {".pdf": "application/pdf"}}.get(kind, {}).get(os.path.splitext(path)[1].lower())
        mime = mime or mimetypes.guess_type(path)[0] or "application/octet-stream"
        media_id = str(uuid.uuid4().int)[:15]
        self.media[media_id] = (mime, content)
        fields = {"id": media_id, "mime_type": mime, "sha256": hashlib.sha256(content).hexdigest()}
        if kind == "audio":
            fields["voice"] = mime.startswith("audio/ogg")
        if kind == "document":
            fields["filename"] = os.path.basename(path)
        if caption:
            fields["caption"] = caption
        self.notify({"type": kind, kind: fields})


def handler(meta):
    class GraphApi(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def log_message(self, *args):
            pass

        def answer(self, status, body, content_type="application/json"):
            data = body if isinstance(body, bytes) else json.dumps(body).encode()
            self.send_response(status)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def error(self, status, code, message):
            self.answer(status, {"error": {"message": message, "type": "OAuthException", "code": code}})

        def authorized(self):
            if self.headers.get("Authorization", "").startswith("Bearer "):
                return True
            self.error(401, 190, "Invalid OAuth access token.")
            return False

        def do_GET(self):
            if not self.authorized():
                return
            name = urllib.parse.urlparse(self.path).path.rsplit("/", 1)[-1]
            if self.path.startswith("/files/") and name in meta.media:
                self.answer(200, meta.media[name][1], meta.media[name][0])
            elif name in meta.media:
                self.answer(200, {"messaging_product": "whatsapp", "id": name, "mime_type": meta.media[name][0],
                                  "file_size": len(meta.media[name][1]),
                                  "url": "http://%s/files/%s" % (self.headers.get("Host"), name)})
            elif name == meta.args.phone_id:
                self.answer(200, {"id": name, "display_phone_number": "+1 555-000-0000", "verified_name": "Simulator"})
            else:
                self.error(400, 100, "Unsupported get request. Object with ID '%s' does not exist" % name)

        def do_POST(self):
            size = int(self.headers.get("Content-Length") or 0)
            if size > MAX_BODY:
                self.close_connection = True
                self.error(413, 0, "Too large")
                return
            body = self.rfile.read(size)
            if not self.authorized():
                return
            if self.path.endswith("/media"):
                self.upload(body)
                return
            try:
                message = json.loads(body)
            except ValueError:
                self.error(400, 100, "Invalid JSON")
                return
            if message.get("status") == "read":
                show("  (read%s)" % (", typing..." if "typing_indicator" in message else ""))
                self.answer(200, {"success": True})
                return
            if meta.fail:
                code, meta.fail = meta.fail, None
                show("  (refused with %d)" % code)
                self.error(429 if code == 130429 else 400, code, "Simulated failure")
                return
            target = message.get("to") or message.get("recipient")
            if message.get("type") == "text":
                show("\n%s <- %s%s\n" % (target, "(reply) " if "context" in message else "", message["text"]["body"]))
            elif message.get("type") == "audio":
                show("\n%s <- audio: %s\n" % (target, meta.media.get(message["audio"].get("id"), ("", b"?"))[1].decode("utf-8", "replace")))
            message_id = "wamid.sim." + uuid.uuid4().hex
            self.answer(200, {"messaging_product": "whatsapp", "messages": [{"id": message_id}]})
            if meta.undelivered:
                code, meta.undelivered = meta.undelivered, None
                threading.Timer(1, meta.tell_undelivered, (message_id, message, code)).start()

        def upload(self, body):
            """Keeps the audio in a file, to be played."""
            boundary = re.search(r"boundary=\"?([^\";]+)", self.headers.get("Content-Type", ""))
            for part in body.split(b"--" + boundary.group(1).encode()) if boundary else []:
                head, _, content = part.partition(b"\r\n\r\n")
                if b"filename=" in head:
                    handle, path = tempfile.mkstemp(prefix="whatsapp-sim-", suffix=".mp3")
                    with os.fdopen(handle, "wb") as f:
                        f.write(content[:-2])
                    media_id = str(uuid.uuid4().int)[:15]
                    meta.media[media_id] = ("text/plain", path.encode())
                    self.answer(200, {"id": media_id})
                    return
            self.error(400, 100, "The file is missing")

    return GraphApi


def run(meta, line):
    """False to stop."""
    command, _, rest = line.partition(" ")
    rest = rest.strip()
    path, _, caption = rest.partition(" ")
    if command == "/quit":
        return False
    if command in ("/audio", "/image", "/pdf") and path:
        meta.send_file({"/audio": "audio", "/image": "image", "/pdf": "document"}[command], path, caption.strip())
    elif command == "/verify" and rest:
        meta.verify(rest)
    elif command == "/again":
        meta.deliver(meta.last)
    elif command == "/hide":
        meta.hidden = not meta.hidden
        show("The number is now %s." % ("hidden" if meta.hidden else "visible"))
    elif command == "/fail" and rest.isdigit():
        meta.fail = int(rest)
        show("The next message of the server is refused with %s." % rest)
    elif command == "/undelivered" and rest.isdigit():
        meta.undelivered = int(rest)
        show("The next message of the server is accepted and then not delivered (%s)." % rest)
    elif command.startswith("/"):
        show(HELP)
    else:
        meta.notify({"type": "text", "text": {"body": line}})
    return True


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("webhook", help="callback URL of the channel, such as http://localhost:3947/public/whatsapp/chn_.../webhook")
    parser.add_argument("--app-secret", required=True, help="the same typed in the channel (any text)")
    parser.add_argument("--phone-id", default="100000000000001", help="phone number ID of the channel (default: %(default)s)")
    parser.add_argument("--from", dest="sender", default="5511987654321", help="number of the person (default: %(default)s)")
    parser.add_argument("--name", default="Ana", help="name of the person (default: %(default)s)")
    parser.add_argument("--host", default="127.0.0.1", help="address of the fake Graph API; 172.17.0.1 for a server in Docker on Linux")
    parser.add_argument("--port", type=int, default=8970, help="default: %(default)s")
    args = parser.parse_args()
    if not args.webhook.startswith(("http://", "https://")):
        parser.error("webhook must be an http address")

    meta = Meta(args)
    server = ThreadingHTTPServer((args.host, args.port), handler(meta))
    server.daemon_threads = True
    threading.Thread(target=server.serve_forever, daemon=True).start()
    show("Graph API on http://%s:%d, phone number ID %s\n%s\n" % (args.host, args.port, args.phone_id, HELP))
    try:
        for line in sys.stdin:
            if line.strip() and not run(meta, line.strip()):
                break
    except KeyboardInterrupt:
        pass
    server.shutdown()


if __name__ == "__main__":
    main()
