import { configure } from '@testing-library/react'

// The views load lazily, so on a busy machine the first render can take longer than the default 1 second.
// Waiting for an element ends as soon as it appears; this only sets how long a missing one is waited for.
configure({ asyncUtilTimeout: 5000 })
