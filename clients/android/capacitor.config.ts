import type { CapacitorConfig } from '@capacitor/cli'

const serverUrl = process.env.CAPACITOR_SERVER_URL?.replace(/\/+$/, '')

const config: CapacitorConfig = {
  appId: 'org.forafdate.patient',
  appName: 'FORAF-DATE',
  webDir: '../web/dist',
  android: {
    path: '.',
    allowMixedContent: true,
  },
  server: {
    androidScheme: 'https',
    ...(serverUrl ? { url: serverUrl } : {}),
  },
}

export default config
