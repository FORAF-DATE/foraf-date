/** The URLs of the app, written only here. */
export const PATHS = {
  root: '/',
  register: '/registro',
  signIn: '/iniciar-sesion',
  home: '/bienvenida',
  profile: '/bienvenida/mis-datos',
  booking: '/bienvenida/reservar',
  appointments: '/bienvenida/mis-citas',
  money: '/bienvenida/mi-dinero',
  history: '/bienvenida/mi-historial',
  /** Public: the QR of every receipt opens it, followed by the receipt's code. */
  verify: '/verify',
} as const
