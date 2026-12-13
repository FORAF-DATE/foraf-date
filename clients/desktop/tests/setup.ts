import { configure } from '@testing-library/react'

// The whole suite runs in parallel; the default 1 s wait is too short on a loaded machine.
configure({ asyncUtilTimeout: 5000 })
