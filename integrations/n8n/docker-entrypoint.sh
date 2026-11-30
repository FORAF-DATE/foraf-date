#!/bin/sh
set -eu

if [ -z "${PATIENTS_WEBHOOK_TOKEN:-}" ] || [ -z "${GMAIL_SENDER_EMAIL:-}" ] || [ -z "${GMAIL_APP_PASSWORD:-}" ]; then
  echo "PATIENTS_WEBHOOK_TOKEN, GMAIL_SENDER_EMAIL and GMAIL_APP_PASSWORD are required" >&2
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
  {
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
  },
];
fs.writeFileSync("/tmp/foraf-credentials.json", JSON.stringify(credentials));
'

n8n import:credentials --input=/tmp/foraf-credentials.json
rm -f /tmp/foraf-credentials.json
n8n import:workflow --input=/n8n-import/patient-welcome-email-workflow.json
n8n publish:workflow --id=forafPatientWelcomeEmail

exec n8n
