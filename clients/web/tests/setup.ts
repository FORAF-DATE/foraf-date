import { afterEach } from 'vitest'
import { configure } from '@testing-library/react'

// On a busy machine the first render can take longer than the default 1 second.
// Waiting for an element ends as soon as it appears; this only sets how long a missing one is waited for.
configure({ asyncUtilTimeout: 5000 })

// What a screen keeps for a reload must not reach the next test.
afterEach(() => window.history.replaceState(null, ''))
