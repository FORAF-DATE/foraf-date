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
if (process.env.WELCOME_WHATSAPP_ENABLED === "true") {
  const token = process.env.WHATSAPP_ACCESS_TOKEN?.trim();
  const phoneId = process.env.WHATSAPP_PHONE_NUMBER_ID;
  const version = process.env.WHATSAPP_GRAPH_API_VERSION;
  const template = process.env.WHATSAPP_TEMPLATE_NAME;
  const language = process.env.WHATSAPP_TEMPLATE_LANGUAGE;
  const recipient = process.env.WHATSAPP_TEST_RECIPIENT?.trim();
  if (!token || !/^\d+$/.test(phoneId || "") || !/^v\d+\.\d+$/.test(version || "")
      || !/^[a-z0-9_]+$/.test(template || "") || !/^[a-z]{2}(?:_(?:[A-Z]{2}|[0-9]{3}))?$/.test(language || "")
      || !/^5939\d{8}$/.test(recipient || "")) {
    throw new Error("Check the WhatsApp token, phone number ID, API version, template, language and required Ecuadorian test recipient");
  }
  credentials.push({
    id: "forafWhatsAppKey1",
    name: "FORAF WhatsApp Cloud API",
    type: "httpHeaderAuth",
    data: { name: "Authorization", value: `Bearer ${token}` },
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
emailNode.parameters.fromEmail = process.env.GMAIL_SENDER_EMAIL;
if (process.env.WELCOME_WHATSAPP_ENABLED === "true") {
  const templateName = process.env.WHATSAPP_TEMPLATE_NAME;
  const language = process.env.WHATSAPP_TEMPLATE_LANGUAGE;
  const testRecipient = process.env.WHATSAPP_TEST_RECIPIENT?.trim() || "";
  const endpoint = `https://graph.facebook.com/${process.env.WHATSAPP_GRAPH_API_VERSION}/${process.env.WHATSAPP_PHONE_NUMBER_ID}/messages`;
  workflow.nodes.push(
    {
      id: "prepare-welcome-whatsapp",
      name: "Prepare Welcome WhatsApp",
      type: "n8n-nodes-base.code",
      typeVersion: 2,
      position: [520, -200],
      parameters: { jsCode: `
const { whatsappNumber, name, eventId } = $input.first().json.body;
if (typeof whatsappNumber !== "string") return [];
const phone = whatsappNumber.trim();
if (!/^(?:0|[+]593)9[0-9]{8}$/.test(phone)) return [];
const to = phone.startsWith("+") ? phone.slice(1) : "593" + phone.slice(1);
const testRecipient = ${JSON.stringify(testRecipient)};
if (to !== testRecipient) return [];
const template = {
  name: ${JSON.stringify(templateName)},
  language: { code: ${JSON.stringify(language)} },
};
if (template.name !== "hello_world") {
  const parameters = [{ type: "text", text: name }];
  if (template.name === "foraf_bienvenida") parameters.push({ type: "text", text: eventId });
  template.components = [{ type: "body", parameters }];
}
return [{ json: { messaging_product: "whatsapp", to, type: "template", template } }];
` },
    },
    {
      id: "send-welcome-whatsapp",
      name: "Send Welcome WhatsApp",
      type: "n8n-nodes-base.httpRequest",
      typeVersion: 4.2,
      position: [780, -200],
      retryOnFail: true,
      maxTries: 3,
      waitBetweenTries: 5000,
      onError: "continueErrorOutput",
      parameters: {
        method: "POST",
        url: endpoint,
        authentication: "genericCredentialType",
        genericAuthType: "httpHeaderAuth",
        sendBody: true,
        specifyBody: "json",
        jsonBody: "={{ JSON.stringify($json) }}",
        options: { timeout: 10000 },
      },
      credentials: { httpHeaderAuth: { id: "forafWhatsAppKey1", name: "FORAF WhatsApp Cloud API" } },
    },
  );
  workflow.connections["Deduplicate by eventId"].main[0].unshift(
    { node: "Prepare Welcome WhatsApp", type: "main", index: 0 },
  );
  workflow.connections["Prepare Welcome WhatsApp"] = {
    main: [[{ node: "Send Welcome WhatsApp", type: "main", index: 0 }]],
  };
}
fs.writeFileSync("/tmp/foraf-patient-welcome-email-workflow.json", JSON.stringify(workflow));
'

n8n import:workflow --input=/tmp/foraf-patient-welcome-email-workflow.json
rm -f /tmp/foraf-patient-welcome-email-workflow.json
n8n publish:workflow --id=forafPatientWelcomeEmail

exec n8n
