#!/bin/sh
set -eu

if [ -z "${PATIENTS_WEBHOOK_TOKEN:-}" ]; then
  echo "PATIENTS_WEBHOOK_TOKEN is required" >&2
  exit 1
fi

export N8N_WELCOME_EMAIL_PROVIDER="${N8N_WELCOME_EMAIL_PROVIDER:-gmail}"
case "$N8N_WELCOME_EMAIL_PROVIDER" in
  gmail)
    if [ -z "${GMAIL_SENDER_EMAIL:-}" ] || [ -z "${GMAIL_APP_PASSWORD:-}" ]; then
      echo "GMAIL_SENDER_EMAIL and GMAIL_APP_PASSWORD are required for Gmail" >&2
      exit 1
    fi
    ;;
  outlook)
    if [ -z "${N8N_OUTLOOK_CREDENTIAL_ID:-}" ]; then
      echo "N8N_OUTLOOK_CREDENTIAL_ID must identify a connected n8n Outlook credential" >&2
      exit 1
    fi
    ;;
  *)
    echo "N8N_WELCOME_EMAIL_PROVIDER must be gmail or outlook" >&2
    exit 1
    ;;
esac

node -e '
const fs = require("fs");
const credentials = [
  {
    id: "forafInboundKey1",
    name: "FORAF Patients Webhook",
    type: "httpHeaderAuth",
    data: {
      name: "Authorization",
      value: `Bearer ${process.env.PATIENTS_WEBHOOK_TOKEN}`,
    },
  },
];
if (process.env.N8N_WELCOME_EMAIL_PROVIDER === "gmail") {
  credentials.push({
    id: "forafGmailSmtp1",
    name: "FORAF Gmail SMTP",
    type: "smtp",
    data: {
      host: "smtp.gmail.com",
      port: 465,
      secure: true,
      user: process.env.GMAIL_SENDER_EMAIL,
      password: process.env.GMAIL_APP_PASSWORD,
    },
  });
}
fs.writeFileSync("/tmp/foraf-credentials.json", JSON.stringify(credentials));
'

n8n import:credentials --input=/tmp/foraf-credentials.json
rm -f /tmp/foraf-credentials.json

if [ "$N8N_WELCOME_EMAIL_PROVIDER" = "outlook" ]; then
  outlook_import=$(mktemp /dev/shm/foraf-outlook.XXXXXX)
  trap 'rm -f -- "$outlook_import"' EXIT
  node -e '
const fs = require("node:fs");
const { DatabaseSync } = require("node:sqlite");
const id = process.env.N8N_OUTLOOK_CREDENTIAL_ID;
let existing;
try {
  const db = new DatabaseSync("/home/node/.n8n/database.sqlite", { readOnly: true });
  existing = db.prepare("SELECT type FROM credentials_entity WHERE id = ?").get(id);
  db.close();
} catch (error) {
  if (error.code !== "ENOENT") throw error;
}
// An existing credential may already hold a refreshed token; never overwrite it.
if (existing?.type === "microsoftOutlookOAuth2Api") process.exit(0);
if (existing) {
  console.error("The configured n8n credential ID is already used by a different credential type.");
  process.exit(1);
}
const bootstrapFile = "/n8n-bootstrap/outlook.json";
if (!fs.existsSync(bootstrapFile)) {
  if (!fs.existsSync("/n8n-bootstrap")) {
    // Local Compose mounts no bootstrap directory; connect the credential in the editor.
    console.error("No Outlook bootstrap is mounted; connect the credential in the n8n editor.");
    process.exit(0);
  }
  console.error("The Outlook bootstrap credential is missing. Publish N8N_OUTLOOK_BOOTSTRAP_CREDENTIAL and bump N8N_CREDENTIALS_VERSION.");
  process.exit(1);
}
try {
  const credential = JSON.parse(fs.readFileSync(bootstrapFile, "utf8"));
  if (credential.id !== id || credential.type !== "microsoftOutlookOAuth2Api" ||
      !credential.data?.oauthTokenData?.refresh_token) throw new Error();
  process.stdout.write(JSON.stringify([credential]));
} catch {
  console.error("Import a connected Outlook credential with a matching ID before using Outlook.");
  process.exit(1);
}
' > "$outlook_import"
  if [ -s "$outlook_import" ]; then
    n8n import:credentials --input="$outlook_import"
  fi
  rm -f -- "$outlook_import"
  trap - EXIT
fi

node -e '
const fs = require("fs");
const workflow = JSON.parse(fs.readFileSync("/n8n-import/patient-welcome-email-workflow.json", "utf8"));
const emailNode = workflow.nodes.find((node) => node.id === "send-welcome-email");
if (!emailNode) {
  throw new Error("The n8n welcome workflow has no send-welcome-email node");
}
if (process.env.N8N_WELCOME_EMAIL_PROVIDER === "outlook") {
  const { toEmail, subject, html } = emailNode.parameters;
  emailNode.type = "n8n-nodes-base.microsoftOutlook";
  emailNode.typeVersion = 2;
  emailNode.parameters = {
    resource: "message",
    operation: "send",
    toRecipients: toEmail,
    subject,
    bodyContent: html,
    additionalFields: { bodyContentType: "html" },
  };
  emailNode.credentials = {
    microsoftOutlookOAuth2Api: {
      id: process.env.N8N_OUTLOOK_CREDENTIAL_ID,
      name: "FORAF Outlook OAuth2",
    },
  };
} else {
  emailNode.parameters.fromEmail = process.env.GMAIL_SENDER_EMAIL;
}
fs.writeFileSync("/tmp/foraf-patient-welcome-email-workflow.json", JSON.stringify(workflow));
'

n8n import:workflow --input=/tmp/foraf-patient-welcome-email-workflow.json
rm -f /tmp/foraf-patient-welcome-email-workflow.json
n8n publish:workflow --id=forafPatientWelcomeEmail

exec n8n
