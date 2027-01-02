#!/usr/bin/env node
// MCP server for the local FORAF-DATE stack: lets an agent look at the services, their logs, their databases and
// RabbitMQ, and run the Playwright E2E tests. It only talks to Docker Compose and the published service ports.
import { execFile } from 'node:child_process'
import { existsSync, readdirSync, readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { promisify } from 'node:util'
import { McpServer } from '@modelcontextprotocol/sdk/server/mcp.js'
import { StdioServerTransport } from '@modelcontextprotocol/sdk/server/stdio.js'
import { z } from 'zod'

const run = promisify(execFile)
const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), '../../..')
const PROFILES = ['--profile', 'patients', '--profile', 'medp', '--profile', 'srvc', '--profile', 'appt', '--profile', 'pay', '--profile', 'mrec', '--profile', 'cord', '--profile', 'e2e']
const MAX_OUTPUT = 20_000

const SERVICES = {
  'ms-auth': { port: process.env.AUTH_PORT || 8080, path: '/actuator/health' },
  'ms-patients': { port: process.env.PATIENTS_PORT || 8081, path: '/actuator/health' },
  'ms-medical-professionals': { port: process.env.MEDP_PORT || 8082, path: '/actuator/health' },
  'ms-service-catalog': { port: process.env.SRVC_PORT || 8083, path: '/actuator/health' },
  'ms-appointments': { port: process.env.APPT_PORT || 8084, path: '/actuator/health' },
  'ms-medical-records': { port: process.env.MREC_PORT || 8086, path: '/actuator/health' },
  'ms-clinical-orders': { port: process.env.CORD_PORT || 8087, path: '/actuator/health' },
  'ms-payments': { port: process.env.PAY_PORT || 8085, path: '/actuator/health' },
  web: { port: process.env.WEB_PORT || 4173, path: '/' },
}

// Compose service of each PostgreSQL database; psql reads the user and database from the container's own variables.
const DATABASES = {
  auth: 'ms-auth-db',
  patients: 'ms-patients-db',
  medp: 'ms-medp-db',
  srvc: 'ms-srvc-db',
  appt: 'ms-appt-db',
  mrec: 'ms-mrec-db',
  cord: 'ms-cord-db',
}

const text = (value) => ({ content: [{ type: 'text', text: value }] })
const failure = (value) => ({ isError: true, content: [{ type: 'text', text: value }] })

function clip(output) {
  return output.length > MAX_OUTPUT ? `[...cut, showing the last ${MAX_OUTPUT} characters]\n${output.slice(-MAX_OUTPUT)}` : output
}

/** Runs a command and returns its output and exit code; a non-zero exit is data for the agent, not an exception. */
async function exec(command, args, { timeout = 60_000, input } = {}) {
  try {
    const child = run(command, args, { cwd: repoRoot, timeout, maxBuffer: 20 * 1024 * 1024, windowsHide: true })
    if (input !== undefined) child.child.stdin.end(input)
    const { stdout, stderr } = await child
    return { code: 0, output: clip(`${stdout}${stderr}`) }
  } catch (error) {
    return { code: typeof error.code === 'number' ? error.code : 1, output: clip(`${error.stdout ?? ''}${error.stderr ?? ''}${error.code && typeof error.code !== 'number' ? error.message : ''}`) }
  }
}

const compose = (...args) => exec('docker', ['compose', ...PROFILES, ...args])

/** Accepts one read-only statement; the database also runs it inside a read-only transaction. */
function readOnlySql(sql) {
  const statement = sql.trim().replace(/;+\s*$/, '')
  if (!/^(select|with|explain|show)\b/i.test(statement)) throw new Error('Only SELECT, WITH, EXPLAIN and SHOW statements are allowed')
  if (statement.includes(';')) throw new Error('Send one statement without semicolons inside it')
  if (/\b(insert|update|delete|drop|alter|truncate|create|grant|revoke|copy|call|do)\b/i.test(statement.replace(/'[^']*'/g, "''"))) {
    throw new Error('The statement contains a keyword that changes data')
  }
  return statement
}

const server = new McpServer({ name: 'foraf-date-e2e', version: '1.0.0' })

server.registerTool('stack_status', {
  description: 'Lists the Docker Compose containers of the local stack with their state and health.',
  inputSchema: {},
}, async () => {
  const { code, output } = await compose('ps', '--all', '--format', 'table {{.Service}}\t{{.State}}\t{{.Status}}')
  return code === 0 ? text(output) : failure(output)
})

server.registerTool('service_health', {
  description: 'Calls the health endpoint of each service (or one) on its published port and reports the HTTP status and body.',
  inputSchema: { service: z.enum(Object.keys(SERVICES)).optional().describe('One service; all of them when omitted') },
}, async ({ service }) => {
  const names = service ? [service] : Object.keys(SERVICES)
  const lines = await Promise.all(names.map(async (name) => {
    const { port, path } = SERVICES[name]
    try {
      const response = await fetch(`http://localhost:${port}${path}`, { signal: AbortSignal.timeout(5000) })
      const body = (await response.text()).replace(/\s+/g, ' ').slice(0, 300)
      return `${name} (:${port}) -> HTTP ${response.status} ${body}`
    } catch (error) {
      return `${name} (:${port}) -> unreachable: ${error.cause?.code ?? error.message}`
    }
  }))
  return text(lines.join('\n'))
})

server.registerTool('service_logs', {
  description: 'Reads the recent logs of a Compose service, optionally keeping only the lines that contain a text.',
  inputSchema: {
    service: z.string().regex(/^[a-z0-9-]+$/).describe('Compose service name, for example ms-auth or ms-medical-professionals'),
    tail: z.number().int().min(1).max(2000).default(200),
    since: z.string().regex(/^\d+[smh]$/).optional().describe('For example 10m'),
    contains: z.string().max(200).optional().describe('Keep only lines that contain this text (case-insensitive)'),
  },
}, async ({ service, tail, since, contains }) => {
  const args = ['logs', '--no-color', '--tail', String(tail)]
  if (since) args.push('--since', since)
  const { code, output } = await compose(...args, service)
  if (code !== 0) return failure(output)
  const lines = contains ? output.split('\n').filter((line) => line.toLowerCase().includes(contains.toLowerCase())) : output.split('\n')
  return text(lines.join('\n') || '(no matching lines)')
})

server.registerTool('db_query', {
  description: 'Runs one read-only SQL statement (SELECT, WITH, EXPLAIN or SHOW) on a service database.',
  inputSchema: {
    database: z.enum(Object.keys(DATABASES)).describe('auth, patients, medp, srvc, appt, mrec or cord'),
    sql: z.string().min(1).max(4000),
  },
}, async ({ database, sql }) => {
  let statement
  try {
    statement = readOnlySql(sql)
  } catch (error) {
    return failure(error.message)
  }
  const script = `BEGIN READ ONLY;\n${statement};\nROLLBACK;\n`
  const { code, output } = await exec('docker', [
    'compose', ...PROFILES, 'exec', '-T', DATABASES[database],
    'sh', '-c', 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"',
  ], { input: script })
  const rows = output.split('\n').filter((line) => !/^(BEGIN|ROLLBACK)$/.test(line.trim())).join('\n').trim()
  return code === 0 ? text(rows) : failure(output)
})

server.registerTool('db_tables', {
  description: 'Lists the tables and columns of a service database.',
  inputSchema: { database: z.enum(Object.keys(DATABASES)).describe('auth, patients, medp, srvc, appt, mrec or cord') },
}, async ({ database }) => {
  const sql = "select table_name, string_agg(column_name, ', ' order by ordinal_position) as columns from information_schema.columns where table_schema = 'public' group by table_name order by table_name"
  const { code, output } = await exec('docker', ['compose', ...PROFILES, 'exec', '-T', DATABASES[database], 'sh', '-c', 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'], { input: `BEGIN READ ONLY;\n${sql};\nROLLBACK;\n` })
  const rows = output.split('\n').filter((line) => !/^(BEGIN|ROLLBACK)$/.test(line.trim())).join('\n').trim()
  return code === 0 ? text(rows) : failure(output)
})

server.registerTool('rabbitmq_queues', {
  description: 'Lists the RabbitMQ queues with their pending messages and consumers.',
  inputSchema: {},
}, async () => {
  const { code, output } = await compose('exec', '-T', 'ms-medp-rabbitmq', 'rabbitmqctl', 'list_queues', 'name', 'messages', 'consumers')
  return code === 0 ? text(output) : failure(output)
})

server.registerTool('run_e2e', {
  description: 'Runs the Playwright E2E tests in the e2e container against the running stack (it must be up). '
    + 'Reports PASSED or FAILED with the exit code, the Playwright summary and, on failure, the failed tests. '
    + 'Use grep to run only the tests whose title contains a text.',
  inputSchema: {
    suite: z.enum(['web', 'desktop', 'all']).default('all'),
    grep: z.string().max(200).optional().describe('Only the tests whose title matches this text'),
  },
}, async ({ suite, grep }) => {
  const extra = grep ? ['--grep', grep] : []
  const { code, output } = await exec('docker', ['compose', ...PROFILES, 'run', '--rm', '--build', '--no-deps', 'e2e', suite, ...extra], { timeout: 600_000 })
  const clean = output.replace(/\u001b\[[0-9;]*m/g, '').split('\n').filter((line) => !/^\s*(Container|Network|Volume)\s/.test(line)).join('\n')
  const totals = clean.split('\n').filter((line) => /^\s*\d+ (passed|failed|skipped|flaky|did not run)/.test(line)).map((line) => line.trim())
  const summary = code === 0 ? 'E2E PASSED' : `E2E FAILED (exit code ${code}). Call e2e_report for the failure details, then service_logs and db_query for the cause.`
  return (code === 0 ? text : failure)(`${summary}\n${totals.join('\n')}\n\n${clip(clean)}`)
})

server.registerTool('inspect_desktop', {
  description: 'Opens the Desktop (Electron) app as each role, visits every section of its navigation without submitting anything, '
    + 'and reports per section: the page structure, console errors, failed requests and a screenshot (saved in '
    + 'artifacts/e2e/test-results/desktop-views). The stack must be up.',
  inputSchema: { role: z.enum(['admin', 'receptionist', 'ophthalmologist', 'all']).default('all') },
}, async ({ role }) => {
  const { code, output } = await exec('docker', ['compose', ...PROFILES, 'run', '--rm', '--build', '--no-deps', '--no-TTY', 'e2e', 'inspect', role], { timeout: 300_000 })
  const start = output.indexOf('[\n  {')
  const end = output.lastIndexOf(']')
  if (code !== 0 || start < 0 || end < start) return failure(clip(output))
  try {
    const roles = JSON.parse(output.slice(start, end + 1))
    const lines = []
    for (const entry of roles) {
      lines.push(`# ${entry.role}${entry.error ? ` - ERROR: ${entry.error}` : ''}`)
      for (const section of entry.sections ?? []) {
        lines.push(`## ${section.section} (${section.url}) screenshot: ${section.screenshot}`)
        lines.push(`console errors: ${section.consoleErrors.length ? section.consoleErrors.join(' | ') : 'none'}`)
        lines.push(`failed requests: ${section.failedRequests.length ? section.failedRequests.join(' | ') : 'none'}`)
        lines.push(section.structure)
      }
    }
    return text(clip(lines.join('\n')))
  } catch {
    return failure(clip(output))
  }
})

server.registerTool('e2e_report', {
  description: 'Reads the failure details (error context, screenshot and trace names) of the last E2E run from artifacts/e2e.',
  inputSchema: { suite: z.enum(['web', 'desktop']).optional() },
}, async ({ suite }) => {
  const root = resolve(repoRoot, 'artifacts/e2e/test-results')
  const suites = suite ? [suite] : ['web', 'desktop']
  const parts = []
  for (const name of suites) {
    const folder = resolve(root, name)
    if (!existsSync(folder)) continue
    for (const test of readdirSync(folder, { withFileTypes: true }).filter((entry) => entry.isDirectory())) {
      const files = readdirSync(resolve(folder, test.name))
      const context = files.includes('error-context.md') ? readFileSync(resolve(folder, test.name, 'error-context.md'), 'utf8').slice(0, 3000) : '(no error context)'
      parts.push(`## ${name}/${test.name}\nFiles: ${files.join(', ')}\n${context}`)
    }
  }
  return text(parts.length ? clip(parts.join('\n\n')) : 'No failed tests in the last run (artifacts/e2e/test-results is empty).')
})

await server.connect(new StdioServerTransport())
