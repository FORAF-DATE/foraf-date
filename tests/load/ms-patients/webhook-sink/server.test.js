'use strict';

const assert = require('node:assert/strict');
const { after, test } = require('node:test');
const { createServer } = require('./server');

const server = createServer('test-token');
let baseUrl;

test('sink validates auth and acknowledges a valid event without delivery', async () => {
    await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
    const address = server.address();
    baseUrl = `http://127.0.0.1:${address.port}`;

    const health = await fetch(`${baseUrl}/health`);
    assert.equal(health.status, 200);

    const unauthorized = await fetch(`${baseUrl}/webhook/welcome`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ eventId: 'event-1', name: 'Test', contactEmail: 'test@gmail.com' }),
    });
    assert.equal(unauthorized.status, 401);

    const invalid = await fetch(`${baseUrl}/webhook/welcome`, {
        method: 'POST',
        headers: {
            Authorization: 'Bearer test-token',
            'Content-Type': 'application/json',
        },
        body: JSON.stringify({ eventId: 'event-1' }),
    });
    assert.equal(invalid.status, 400);

    const accepted = await fetch(`${baseUrl}/webhook/welcome`, {
        method: 'POST',
        headers: {
            Authorization: 'Bearer test-token',
            'Content-Type': 'application/json',
        },
        body: JSON.stringify({ eventId: 'event-1', name: 'Test', contactEmail: 'test@gmail.com' }),
    });
    assert.equal(accepted.status, 202);
    assert.deepEqual(await accepted.json(), { eventId: 'event-1', status: 'SENT' });
});

after(async () => {
    if (server.listening) {
        await new Promise((resolve, reject) => {
            server.close((error) => error ? reject(error) : resolve());
        });
    }
});
