import { expect, test } from '@playwright/test'

test('el inicio de sesión pide los dos datos y rechaza credenciales incorrectas con un mensaje claro', async ({ page }) => {
  await page.goto('/iniciar-sesion')
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await expect(page.getByText('Ingresa tu usuario.')).toBeVisible()
  await expect(page.getByText('Ingresa tu contraseña.')).toBeVisible()

  await page.getByLabel('Nombre de usuario').fill('usuario.que.no.existe')
  await page.getByLabel('Contraseña', { exact: true }).fill('Example password 42')
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await expect(page.getByText('El usuario o la contraseña no son correctos.')).toBeVisible()
  await expect(page).toHaveURL(/\/iniciar-sesion$/)
})

test('el registro valida los campos y que las contraseñas coincidan', async ({ page }) => {
  await page.goto('/registro')
  await page.getByRole('button', { name: 'Crear cuenta' }).click()
  await expect(page.getByText('Ingresa tu usuario.')).toBeVisible()

  await page.getByLabel('Nombre de usuario').fill(`e2e.val.${Date.now()}`)
  await page.getByLabel('Contraseña', { exact: true }).fill('Example password 42')
  await page.getByLabel('Confirmar contraseña').fill('Another password 43')
  await page.getByRole('button', { name: 'Crear cuenta' }).click()
  await expect(page.getByText('Las contraseñas no coinciden.')).toBeVisible()
  await expect(page).toHaveURL(/\/registro$/)
})
