'use strict';

const http = require('node:http');

const MAX_BODY_BYTES = 64 * 1024;

function createServer(token) {
    if (typeof token !== 'string' || token.length === 0) {
        throw new Error('PATIENTS_WEBHOOK_TOKEN is required');
    }

    return http.createServer((request, response) => {
        if (request.method === 'GET' && request.url === '/health') {
            response.writeHead(200, { 'Content-Type': 'application/json' });
            response.end('{"status":"UP"}');
            return;
        }

        if (request.method !== 'POST' || request.url !== '/webhook/welcome') {
            response.writeHead(404);
            response.end();
            return;
        }

        if (request.headers.authorization !== `Bearer ${token}`) {
            response.writeHead(401);
            response.end();
            return;
        }

        let body = '';
        let bodySize = 0;
        let tooLarge = false;
        request.on('data', (chunk) => {
            bodySize += chunk.length;
            if (bodySize > MAX_BODY_BYTES) {
                tooLarge = true;
                response.writeHead(413);
                response.end();
                return;
            }
            body += chunk.toString('utf8');
        });
        request.on('end', () => {
            if (tooLarge) {
                return;
            }
            let event;
            try {
                event = JSON.parse(body);
            } catch (error) {
                response.writeHead(400);
                response.end();
                return;
            }
            if (!event
                || typeof event.eventId !== 'string'
                || event.eventId.trim().length === 0
                || typeof event.name !== 'string'
                || event.name.trim().length === 0
                || typeof event.contactEmail !== 'string'
                || event.contactEmail.trim().length === 0) {
                response.writeHead(400);
                response.end();
                return;
            }
            response.writeHead(202, { 'Content-Type': 'application/json' });
            response.end(JSON.stringify({ eventId: event.eventId, status: 'SENT' }));
        });
    });
}

if (require.main === module) {
    const port = Number(process.env.PORT || 5679);
    createServer(process.env.PATIENTS_WEBHOOK_TOKEN).listen(port, '0.0.0.0');
}

module.exports = { createServer };
