const plain = (text: string) => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase()

/** Whether a name contains what was typed, ignoring case and accents. */
export const matchesName = (name: string | null | undefined, typed: string) =>
  plain(name ?? '').includes(plain(typed.trim()))
