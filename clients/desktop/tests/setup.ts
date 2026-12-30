import { afterEach } from 'vitest'
import { configure } from '@testing-library/react'

// The whole suite runs in parallel; the default 1 s wait is too short on a loaded machine.
configure({ asyncUtilTimeout: 5000 })

// What a screen keeps for a reload must not reach the next test.
afterEach(() => window.history.replaceState(null, ''))
