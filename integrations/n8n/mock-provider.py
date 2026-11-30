"""Local WhatsApp Cloud API simulator used to verify the n8n workflow."""

import json
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from uuid import uuid4


class Provider(BaseHTTPRequestHandler):
    def do_POST(self):
        try:
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            template = body["template"]
            valid = (
                self.path == "/messages"
                and self.headers.get("Authorization")
                == ("Bearer " + os.environ["WHATSAPP_ACCESS_TOKEN"])
                and body["messaging_product"] == "whatsapp"
                and body["type"] == "template"
                and body["to"].isdigit()
                and template["name"]
                and template["language"]["code"]
            )
        except (KeyError, TypeError, ValueError):
            valid = False

        if not valid:
            self.respond(400, {"error": "invalid mock request"})
        elif os.environ.get("WHATSAPP_MOCK_RESPONSE") == "ambiguous":
            print("mock template request: ambiguous", flush=True)
            self.respond(503, {"error": "simulated uncertain outcome"})
        else:
            print("mock template request: accepted", flush=True)
            self.respond(200, {"messages": [{"id": f"wamid.mock.{uuid4()}"}]})

    def respond(self, status, body):
        data = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


if __name__ == "__main__":
    ThreadingHTTPServer(("", 8090), Provider).serve_forever()
