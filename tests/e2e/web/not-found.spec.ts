import { expect, test } from '@playwright/test'

test('una dirección que no existe muestra su propia página y permite volver al inicio', async ({ page }) => {
  await page.goto('/ruta-que-no-existe')
  await expect(page.getByRole('heading', { name: 'No encontramos esta página' })).toBeVisible()
  await expect(page.getByText('La dirección no existe o ya no está disponible.')).toBeVisible()

  // Without a session the way home ends at the sign-in form.
  await page.getByRole('link', { name: 'Ir al inicio' }).click()
  await expect(page).toHaveURL(/\/iniciar-sesion$/)
})
