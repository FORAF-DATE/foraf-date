#!/bin/sh
set -eu

umask 077
credentials="$(mktemp)"
trap 'rm -f "$credentials"' EXIT

node - "$credentials" <<'NODE'
const fs = require('node:fs');
const env = process.env;
const url = new URL(env.WHATSAPP_MESSAGES_URL);
if (!/^\+5939\d{8}$/.test(env.WHATSAPP_TEST_NUMBER)
    || !['http:', 'https:'].includes(url.protocol)
    || url.username || url.password
    || (url.protocol === 'http:' && url.hostname !== 'whatsapp-mock')) {
  throw new Error('Set a normalized Ecuadorian test number and an HTTPS messages URL (or the local whatsapp-mock).');
}

fs.writeFileSync(process.argv[2], JSON.stringify([
  {
    id: 'forafWelcomePg01', name: 'FORAF Delivery PostgreSQL', type: 'postgres',
    data: {
      host: 'n8n-db', port: 5432, database: 'n8n_delivery', user: 'n8n_delivery',
      password: env.N8N_DELIVERY_DB_PASSWORD, ssl: 'disable',
    },
  },
  {
    id: 'forafInboundKey1', name: 'FORAF Patients Webhook', type: 'httpHeaderAuth',
    data: { name: 'Authorization', value: 'Bearer ' + env.PATIENTS_WEBHOOK_TOKEN },
  },
  {
    id: 'forafWhatsapp001', name: 'FORAF WhatsApp Cloud', type: 'httpHeaderAuth',
    data: { name: 'Authorization', value: 'Bearer ' + env.WHATSAPP_ACCESS_TOKEN },
  },
]));
NODE

n8n import:credentials --input="$credentials"
rm -f "$credentials"
n8n import:workflow --input=/foraf/patient-welcome.json
n8n publish:workflow --id=forafPatientWelcome
exec n8n start
