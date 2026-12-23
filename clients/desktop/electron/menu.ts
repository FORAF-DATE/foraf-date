import { Menu } from 'electron'

/** The default Electron menu is in English; this one keeps the same shortcuts with Spanish labels. */
const applicationMenu: Electron.MenuItemConstructorOptions[] = [
  { label: 'Archivo', submenu: [{ role: 'quit', label: 'Salir' }] },
  {
    label: 'Editar',
    submenu: [
      { role: 'undo', label: 'Deshacer' },
      { role: 'redo', label: 'Rehacer' },
      { type: 'separator' },
      { role: 'cut', label: 'Cortar' },
      { role: 'copy', label: 'Copiar' },
      { role: 'paste', label: 'Pegar' },
      { role: 'selectAll', label: 'Seleccionar todo' },
    ],
  },
  {
    label: 'Ver',
    submenu: [
      { role: 'reload', label: 'Recargar' },
      { type: 'separator' },
      { role: 'resetZoom', label: 'Tamaño real' },
      { role: 'zoomIn', label: 'Acercar' },
      { role: 'zoomOut', label: 'Alejar' },
      { type: 'separator' },
      { role: 'togglefullscreen', label: 'Pantalla completa' },
    ],
  },
  {
    label: 'Ventana',
    submenu: [{ role: 'minimize', label: 'Minimizar' }, { role: 'close', label: 'Cerrar' }],
  },
]

export function setApplicationMenu() {
  Menu.setApplicationMenu(Menu.buildFromTemplate(applicationMenu))
}
