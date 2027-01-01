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
  orders: '/bienvenida/mis-ordenes',
  /** Public: the QR of every receipt opens it, followed by the receipt's code. */
  verify: '/verify',
  /** Public: the QR of every order opens it, followed by the order's code. */
  verifyOrder: '/verify-order',
} as const
