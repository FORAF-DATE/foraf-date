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
