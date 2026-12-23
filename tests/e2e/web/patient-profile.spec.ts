import { expect, test, type Page } from '@playwright/test'

const PASSWORD = 'Example password 42'

/** A new valid Ecuadorian cédula on every call, because a cédula can only be registered once. */
let sequence = Date.now() % 1_000_000
function cedula() {
  const digits = `010${String(sequence++ % 1_000_000).padStart(6, '0')}`
  const sum = [...digits].reduce((total, digit, index) => {
    const value = Number(digit) * (index % 2 === 0 ? 2 : 1)
    return total + (value > 9 ? value - 9 : value)
  }, 0)
  return digits + ((10 - (sum % 10)) % 10)
}

/** The profile lives in its own section; a reload goes back to the home one. */
async function openMyData(page: Page) {
  await page.getByRole('complementary', { name: 'Menú del paciente' })
    .getByRole('button', { name: 'Mis datos', exact: true }).click()
}

async function signUpAndSignIn(page: Page) {
  const username = `e2e.p${sequence++}${Date.now()}`
  await page.goto('/registro')
  await page.getByLabel('Nombre de usuario').fill(username)
  await page.getByLabel('Contraseña', { exact: true }).fill(PASSWORD)
  await page.getByLabel('Confirmar contraseña').fill(PASSWORD)
  await page.getByRole('button', { name: 'Crear cuenta' }).click()
  await expect(page).toHaveURL(/\/iniciar-sesion$/)
  await page.getByLabel('Nombre de usuario').fill(username)
  await page.getByLabel('Contraseña', { exact: true }).fill(PASSWORD)
  await page.getByRole('button', { name: 'Ingresar' }).click()
  await expect(page).toHaveURL(/\/bienvenida$/)
  await openMyData(page)
}

async function fillProfile(page: Page, identificationNumber: string) {
  await page.getByRole('button', { name: 'Completar mis datos' }).click()
  const form = page.getByRole('dialog')
  await form.getByLabel('Nombre completo').fill('Paciente de Prueba')
  await form.getByLabel('Cédula').fill(identificationNumber)
  await form.getByLabel('Fecha de nacimiento').fill('15/05/1990')
  await form.getByLabel('Celular / WhatsApp').fill('0991234567')
  await form.getByLabel('Correo de contacto').fill('paciente.prueba')
  await form.getByRole('button', { name: 'Guardar mi perfil' }).click()
  return form
}

test('completar el perfil, conservarlo y editar los datos de contacto', async ({ page }) => {
  await signUpAndSignIn(page)

  await page.getByRole('button', { name: 'Completar mis datos' }).click()
  const form = page.getByRole('dialog')
  await form.getByRole('button', { name: 'Guardar mi perfil' }).click()
  await expect(form.getByText('Ingresa tu nombre completo.')).toBeVisible()
  await expect(form.getByText('Ingresa tu cédula.')).toBeVisible()
  await form.getByRole('button', { name: 'Cancelar' }).click()

  const identificationNumber = cedula()
  await fillProfile(page, identificationNumber)
  await expect(page.getByText('Perfil completado correctamente.')).toBeVisible()
  await page.reload()
  await openMyData(page)
  await expect(page.getByText(identificationNumber)).toBeVisible()
  await expect(page.getByText('paciente.prueba@gmail.com')).toBeVisible()

  await page.getByRole('button', { name: 'Editar mis datos' }).click()
  await expect(form.getByLabel('Cédula')).toHaveCount(0)
  // Clearing only the mobile number changes nothing: the form says so instead of closing in silence.
  // The dialog opens before the saved data reaches its fields.
  await expect(form.getByLabel('Celular / WhatsApp')).toHaveValue('0991234567')
  await form.getByLabel('Celular / WhatsApp').fill('')
  await form.getByRole('button', { name: 'Guardar cambios' }).click()
  await expect(form.getByText('Ingresa tu número de celular.')).toBeVisible()
  await form.getByLabel('Celular / WhatsApp').fill('0991234567')
  await form.getByLabel('Dirección domiciliaria').fill('Cotacachi, calle Bolívar')
  await form.getByRole('button', { name: 'Guardar cambios' }).click()
  await expect(page.getByText('Tus datos se actualizaron correctamente.')).toBeVisible()
  await page.reload()
  await openMyData(page)
  await expect(page.getByText('Cotacachi, calle Bolívar')).toBeVisible()
})

test('no permite registrar la cédula de otro paciente', async ({ page }) => {
  const identificationNumber = cedula()
  await signUpAndSignIn(page)
  await fillProfile(page, identificationNumber)
  await expect(page.getByText('Perfil completado correctamente.')).toBeVisible()
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()
  await expect(page).toHaveURL(/\/iniciar-sesion$/)

  await signUpAndSignIn(page)
  const form = await fillProfile(page, identificationNumber)
  await expect(form.getByText('Esta cédula ya está registrada.')).toBeVisible()
})
