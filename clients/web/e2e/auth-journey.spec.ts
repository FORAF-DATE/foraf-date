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

  await expect(page.getByText('Cuenta creada')).toBeVisible()
  await expect(page).toHaveURL(/\/iniciar-sesion$/)

  await page.getByLabel('Nombre de usuario').fill(username)
  await page.getByLabel('Contraseña', { exact: true }).fill(PASSWORD)
  await page.getByRole('button', { name: 'Ingresar' }).click()

  await expect(page).toHaveURL(/\/bienvenida$/)
  await expect(page.getByRole('heading', { name: 'Bienvenido/a', exact: true })).toBeVisible()
  const patientMenu = page.getByRole('complementary', { name: 'Menú del paciente' })
  await expect(patientMenu.getByText(username, { exact: true })).toBeVisible()
  expect(await page.evaluate(() => sessionStorage.getItem('foraf-date.patient.token'))).toBeTruthy()

  const logoutResponse = page.waitForResponse(
    (response) =>
      response.url().includes('/api/auth/logout') && response.request().method() === 'POST',
  )
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()
  expect((await logoutResponse).status()).toBe(204)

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
