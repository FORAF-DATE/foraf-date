#!/bin/sh
set -eu

if [ -z "${PATIENTS_WEBHOOK_TOKEN:-}" ]; then
  echo "PATIENTS_WEBHOOK_TOKEN is required" >&2
  exit 1
fi

# Both senders are always configured; the workflow picks one by the recipient's domain.
if [ -z "${GMAIL_SENDER_EMAIL:-}" ] || [ -z "${GMAIL_APP_PASSWORD:-}" ] || [ -z "${OUTLOOK_SENDER_EMAIL:-}" ]; then
  echo "N8N_GMAIL_SENDER_EMAIL, N8N_GMAIL_BOOTSTRAP_CREDENTIAL and N8N_HOTMAIL_OUTLOOK_SENDER_EMAIL are required" >&2
  exit 1
fi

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
fs.writeFileSync("/tmp/foraf-credentials.json", JSON.stringify(credentials));
'

n8n import:credentials --input=/tmp/foraf-credentials.json
rm -f /tmp/foraf-credentials.json

outlook_import=$(mktemp /dev/shm/foraf-outlook.XXXXXX)
outlook_id_file=$(mktemp /dev/shm/foraf-outlook-id.XXXXXX)
trap 'rm -f -- "$outlook_import" "$outlook_id_file"' EXIT
# The Outlook credential ID comes from the bootstrap credential or from the one already stored in n8n.
OUTLOOK_ID_FILE="$outlook_id_file" node -e '
const fs = require("node:fs");
const { DatabaseSync } = require("node:sqlite");
const type = "microsoftOutlookOAuth2Api";
let stored = [];
try {
  const db = new DatabaseSync("/home/node/.n8n/database.sqlite", { readOnly: true });
  stored = db.prepare("SELECT id FROM credentials_entity WHERE type = ? ORDER BY updatedAt DESC").all(type);
  db.close();
} catch (error) {
  if (error.code !== "ENOENT" && !/no such table/.test(error.message)) throw error;
}
const placeholderId = "forafOutlookOid1";
const useId = (id) => fs.writeFileSync(process.env.OUTLOOK_ID_FILE, id);
const bootstrapFile = "/n8n-bootstrap/outlook.json";
let credential;
if (fs.existsSync(bootstrapFile)) {
  try {
    credential = JSON.parse(fs.readFileSync(bootstrapFile, "utf8"));
    if (!/^[A-Za-z0-9_-]+$/.test(credential.id) || credential.type !== type ||
        !credential.data?.oauthTokenData?.refresh_token) throw new Error();
  } catch {
    console.error("The Outlook bootstrap credential is not a connected Outlook credential.");
    process.exit(1);
  }
}
if (credential) {
  useId(credential.id);
  // An existing credential may already hold a refreshed token; never overwrite it.
  if (!stored.some((row) => row.id === credential.id)) process.stdout.write(JSON.stringify([credential]));
} else if (stored.some((row) => row.id !== placeholderId)) {
  useId(stored.find((row) => row.id !== placeholderId).id);
} else if (fs.existsSync("/n8n-bootstrap") && !stored.length) {
  console.error("The Outlook credential is missing. Publish N8N_OUTLOOK_HOTMAIL_BOOTSTRAP_CREDENTIAL and deploy.");
  process.exit(1);
} else {
  // Local Compose mounts no bootstrap directory: n8n needs a credential to publish the workflow, so an
  // empty one is created for the mailbox to be connected in the editor.
  useId(placeholderId);
  if (!stored.length) {
    process.stdout.write(JSON.stringify([{ id: placeholderId, name: "FORAF Outlook OAuth2", type, data: {} }]));
  }
}
' > "$outlook_import"
if [ -s "$outlook_import" ]; then
  n8n import:credentials --input="$outlook_import"
fi
OUTLOOK_CREDENTIAL_ID=$(cat "$outlook_id_file")
export OUTLOOK_CREDENTIAL_ID
rm -f -- "$outlook_import" "$outlook_id_file"
trap - EXIT

node -e '
const fs = require("fs");
const workflow = JSON.parse(fs.readFileSync("/n8n-import/patient-welcome-email-workflow.json", "utf8"));
const node = (id) => {
  const found = workflow.nodes.find((candidate) => candidate.id === id);
  if (!found) throw new Error("The n8n welcome workflow has no " + id + " node");
  return found;
};
const gmail = node("send-welcome-email");
const outlook = node("send-with-outlook");
gmail.parameters.fromEmail = process.env.GMAIL_SENDER_EMAIL;
// The message is written once, in the Gmail node.
outlook.parameters.subject = gmail.parameters.subject;
outlook.parameters.bodyContent = gmail.parameters.html;
outlook.parameters.additionalFields.from = process.env.OUTLOOK_SENDER_EMAIL;
outlook.credentials.microsoftOutlookOAuth2Api.id = process.env.OUTLOOK_CREDENTIAL_ID;
fs.writeFileSync("/tmp/foraf-patient-welcome-email-workflow.json", JSON.stringify(workflow));
'

n8n import:workflow --input=/tmp/foraf-patient-welcome-email-workflow.json
rm -f /tmp/foraf-patient-welcome-email-workflow.json
n8n publish:workflow --id=forafPatientWelcomeEmail

exec n8n
