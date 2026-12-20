// Opens the built Desktop app once per role, visits every section of its navigation and prints a JSON report:
// page text structure, console errors, failed requests and a screenshot per section. Used by the MCP tool
// `inspect_desktop`; it changes nothing (it only reads, and never submits a form).
import { _electron } from '@playwright/test'
import { mkdtemp, mkdir, rm } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { tmpdir } from 'node:os'
import * as path from 'node:path'
import { fileURLToPath } from 'node:url'

const here = path.dirname(fileURLToPath(import.meta.url))
const appDir = process.env.E2E_DESKTOP_APP_DIR || path.resolve(here, '../../../clients/desktop')
const shots = process.env.E2E_VIEWS_DIR || path.resolve(here, '../test-results/desktop-views')
const electronPath = createRequire(import.meta.url)('electron')

const ROLES = {
  ADMIN: { key: 'ADMIN', username: 'admin.test' },
  RECEPTIONIST: { key: 'RECEPTIONIST', username: 'receptionist.test' },
  OPHTHALMOLOGIST: { key: 'OPHTHALMOLOGIST', username: 'ophthalmologist.test' },
}

const wanted = (process.argv[2] || 'all').toUpperCase()
const roles = wanted === 'ALL' ? Object.values(ROLES) : [ROLES[wanted]].filter(Boolean)
if (roles.length === 0) {
  console.error(`Unknown role '${process.argv[2]}': use admin, receptionist, ophthalmologist or all`)
  process.exit(2)
}

await mkdir(shots, { recursive: true })
const report = []

for (const role of roles) {
  const password = process.env[`AUTH_SEED_${role.key}_PASSWORD`]
  const username = process.env[`AUTH_SEED_${role.key}_USERNAME`] || role.username
  if (!password) {
    report.push({ role: role.key, error: `AUTH_SEED_${role.key}_PASSWORD is not set` })
    continue
  }
  const profile = await mkdtemp(path.join(tmpdir(), 'foraf-desktop-views-'))
  const app = await _electron.launch({
    executablePath: electronPath,
    args: [appDir, `--user-data-dir=${profile}`, ...(process.env.CI ? ['--no-sandbox'] : [])],
    env: { ...process.env, NODE_ENV: 'production' },
  })
  const entry = { role: role.key, sections: [] }
  try {
    const page = await app.firstWindow()
    let consoleErrors = []
    let failedRequests = []
    page.on('console', (message) => { if (message.type() === 'error') consoleErrors.push(message.text().slice(0, 300)) })
    page.on('pageerror', (error) => consoleErrors.push(String(error).slice(0, 300)))
    page.on('response', (response) => { if (response.status() >= 400) failedRequests.push(`${response.status()} ${response.request().method()} ${response.url()}`) })

    await page.getByLabel('Nombre de usuario').fill(username)
    await page.getByLabel('Contraseña').fill(password)
    await page.getByRole('button', { name: 'Ingresar' }).click()
    await page.getByRole('button', { name: 'Cerrar sesión' }).waitFor({ timeout: 20000 })

    const nav = page.getByRole('navigation', { name: 'Navegación principal' }).getByRole('link')
    const names = (await nav.allInnerTexts()).map((name) => name.trim())
    for (const name of names) {
      consoleErrors = []
      failedRequests = []
      await page.getByRole('navigation', { name: 'Navegación principal' }).getByRole('link', { name, exact: true }).click()
      await page.waitForLoadState('networkidle').catch(() => {})
      await page.waitForTimeout(800)
      const file = path.join(shots, `${role.key.toLowerCase()}-${name.replace(/[^a-z0-9]+/gi, '-').toLowerCase()}.png`)
      await page.screenshot({ path: file })
      entry.sections.push({
        section: name,
        url: page.url().replace(/^.*#/, '#'),
        structure: (await page.locator('main').first().ariaSnapshot().catch(() => '(no main region)')).slice(0, 2500),
        consoleErrors: [...consoleErrors],
        failedRequests: [...failedRequests],
        screenshot: path.basename(file),
      })
    }
  } catch (error) {
    entry.error = String(error.message || error).split('\n')[0]
  } finally {
    await app.close().catch(() => {})
    await rm(profile, { recursive: true, force: true, maxRetries: 5 })
  }
  report.push(entry)
}

console.log(JSON.stringify(report, null, 2))
