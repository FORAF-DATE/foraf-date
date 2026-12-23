import type { StaffBridges } from '../../shared/bridge'

/** Outside Electron, as in browser development, the bridges do not exist. */
declare global {
  interface Window extends Partial<StaffBridges> {}
}
