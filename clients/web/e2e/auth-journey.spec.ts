import { expect, test } from '@playwright/test'

const PASSWORD = 'Example password 42'

test('registro, inicio de sesión, acceso privado y cierre de sesión', async ({ page }) => {
  const username = `e2e.${Date.now()}`

  await page.goto('/')
  await expect(page).toHaveURL(/\/iniciar-sesion$/)
  await page.getByRole('link', { name: /Primera vez\? Crear cuenta/ }).click()

  await expect(page).toHaveURL(/\/registro$/)
  await page.getByLabel('Nombre de usuario').fill(username)
  await page.getByLabel('Contraseña', { exact: true }).fill(PASSWORD)
  await page.getByLabel('Confirmar contraseña').fill(PASSWORD)
  await page.getByRole('button', { name: 'Crear cuenta' }).click()

  await expect(page).toHaveURL(/\/iniciar-sesion$/)
  await expect(page.getByText('Cuenta creada')).toBeVisible()

  await page.getByLabel('Nombre de usuario').fill(username)
  await page.getByLabel('Contraseña', { exact: true }).fill(PASSWORD)
  await page.getByRole('button', { name: 'Ingresar' }).click()

  await expect(page).toHaveURL(/\/bienvenida$/)
  await expect(page.getByRole('heading', { name: 'Bienvenido/a', exact: true })).toBeVisible()
  const patientMenu = page.getByRole('complementary', { name: 'Menú del paciente' })
  await expect(patientMenu.getByText(username, { exact: true })).toBeVisible()
  const sessionCookie = (await page.context().cookies()).find(({ name }) => name === 'foraf_session')
  expect(sessionCookie?.httpOnly).toBe(true)
  expect(await page.evaluate(() => document.cookie)).not.toContain('foraf_session=')
  expect(await page.evaluate(() => [sessionStorage.getItem('foraf-date.patient.token'),
    localStorage.getItem('foraf-date.patient.token')])).toEqual([null, null])
  await page.reload()
  await expect(patientMenu.getByText(username, { exact: true })).toBeVisible()
  expect((await page.request.get('/api/patients/me')).status()).toBe(404)

  const logoutResponse = page.waitForResponse(
    (response) =>
      response.url().includes('/api/auth/logout') && response.request().method() === 'POST',
  )
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()
  expect((await logoutResponse).status()).toBe(204)
  expect((await page.context().cookies()).some(({ name }) => name === 'foraf_session')).toBe(false)
  for (const endpoint of ['/api/auth/patients/me', '/api/patients/me']) {
    const replay = await page.request.get(endpoint, {
      headers: { Cookie: `foraf_session=${sessionCookie?.value}` },
    })
    expect(replay.status()).toBe(401)
  }

  await expect(page).toHaveURL(/\/iniciar-sesion$/)
  expect(await page.evaluate(() => sessionStorage.getItem('foraf-date.patient.token'))).toBeNull()

  await page.goBack()
  await expect(page).not.toHaveURL(/\/bienvenida$/)
  await expect(patientMenu).toHaveCount(0)
  expect(await page.evaluate(() => sessionStorage.getItem('foraf-date.patient.token'))).toBeNull()

  await page.goto('/bienvenida')
  await expect(page).toHaveURL(/\/iniciar-sesion$/)
  await expect(patientMenu).toHaveCount(0)
  expect(await page.evaluate(() => sessionStorage.getItem('foraf-date.patient.token'))).toBeNull()
})
